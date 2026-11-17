package es.uclm.go.server;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.ErrorBaseDatos;
import es.uclm.go.server.datos.Estadisticas;
import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.server.datos.RepositorioJugadores.ResultadoLogin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ScheduledFuture;

/**
 * La sala del servidor: quién está conectado, qué partidas hay y dónde está cada uno.
 * Recibe cada mensaje ya leído y decide qué hacer con él. Su propio objeto es el cerrojo
 * único del servidor: todo lo que cambia la sala o una partida se hace con él cogido, así que
 * esos mensajes se procesan de uno en uno aunque lleguen por varios hilos a la vez.
 * <p>
 * La regla es que <b>con el cerrojo cogido nunca se espera a nada lento</b>: ni a la red
 * (enviar() solo deja el mensaje en la cola del cliente) ni a la base de datos. Por eso el
 * login solo usa el cerrojo en sus pasos rápidos, las consultas (STATS, RANKING, HISTORY y
 * REPLAY) se atienden sin él y las partidas las guarda un GuardadorPartidas en segundo plano.
 */
public final class Sala {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(Sala.class);

    /** Lo que ve un cliente si MySQL no responde. */
    private static final String MENSAJE_BBDD_CAIDA =
            "El servidor no puede acceder a la base de datos. Inténtalo más tarde.";

    /** Contraseñas incorrectas que se admiten desde una misma dirección en INTENTOS_VENTANA_MS. */
    static final int INTENTOS_MAXIMOS = 5;
    private static final long INTENTOS_VENTANA_MS = 60_000;
    /** Mensajes de chat que puede enviar un jugador en CHAT_VENTANA_MS. */
    static final int CHAT_MAXIMO = 5;
    private static final long CHAT_VENTANA_MS = 3_000;
    /** Cada cuánto se repasa la cola de partida rápida mientras haya alguien esperando. */
    private static final long REPASO_COLA_MS = 1_000;
    /** Si nadie le empareja en este tiempo, a quien espera en la partida rápida le toca un bot. */
    static final long ESPERA_ANTES_DE_BOT_MS = 20_000;

    // Atributos
    private final RepositorioJugadores repositorio;
    private final GuardadorPartidas guardador;
    /** Jugadores que han entrado, por nombre, en el orden en que llegaron. */
    private final Map<String, Participante> conectados = new LinkedHashMap<>();
    /** Partidas abiertas, por número. */
    private final Map<Integer, GameSession> partidas = new LinkedHashMap<>();
    /** La partida en la que está cada participante (si no aparece, está en la sala). */
    private final Map<Participante, GameSession> ubicacion = new HashMap<>();
    private final Random azar = new Random();
    /** Los bots residentes que viven en la sala. */
    private final List<BotResidente> bots = new ArrayList<>();
    /** Lo que espera alguien en la partida rápida antes de que se le ofrezca un bot como rival. */
    private long esperaAntesDeBotMs = ESPERA_ANTES_DE_BOT_MS;
    /** Los retos sin contestar, por el nombre de quien reta (cada jugador solo puede tener uno pendiente). */
    private final Map<String, Reto> retos = new HashMap<>();
    /** Los que han pedido partida rápida y esperan a que se les encuentre rival. */
    private final ColaEmparejamiento cola = new ColaEmparejamiento();
    /** La tarea que repasa la cola cada poco, mientras haya alguien esperando; null si no hay nadie. */
    private ScheduledFuture<?> repasoCola;
    /** La última partida terminada de cada jugador, por si pide la revancha (la misma para los dos). */
    private final Map<String, Revancha> revanchas = new HashMap<>();
    /** Jugadores desconectados a los que se espera: su nombre y a quién se dio por perdido si no vuelven. */
    private final Map<String, Ausencia> ausentes = new HashMap<>();
    /** Jugadores que se están eliminando de la BBDD ahora mismo: no pueden entrar hasta que acabe. */
    private final java.util.Set<String> eliminando = new java.util.HashSet<>();
    private int plazoReconexionS = Protocol.PLAZO_RECONEXION_S;
    /** La tarea que hará caer la bandera de cada partida con límite de tiempo, por número de partida. */
    private final Map<Integer, ScheduledFuture<?>> banderas = new HashMap<>();
    /** Lo que pasa sin que nadie envíe un mensaje (relojes, plazos...): entra por este mismo cerrojo. */
    private final Planificador planificador = new Planificador(this);
    /** Frena a quien prueba contraseñas una tras otra desde la misma dirección. */
    private final LimiteDeFrecuencia intentosFallidos = new LimiteDeFrecuencia(INTENTOS_MAXIMOS, INTENTOS_VENTANA_MS);
    /** Frena a quien llena el chat de mensajes. */
    private final LimiteDeFrecuencia mensajesChat = new LimiteDeFrecuencia(CHAT_MAXIMO, CHAT_VENTANA_MS);
    private int siguienteId = 1;
    /** Quien se entera de los cambios (la ventana). Por defecto, nadie: un oyente que no hace nada. */
    private SalaListener oyente = new SalaListener() {
        @Override
        public void salaCambiada(Map<String, String> conectados, List<ResumenPartida> partidas) {
        }

        @Override
        public void registrar(String texto) {
        }
    };

    /** Lo que hace la sala cuando el guardador en segundo plano termina con una partida. */
    private final GameSession.OyenteGuardado oyenteGuardado = new GameSession.OyenteGuardado() {
        @Override
        public void partidaGuardada(GameSession partida) {
            if (guardador.isEnSegundoPlano()) {
                enviarEstadisticasNuevas(partida);
            }
        }

        @Override
        public void partidaNoGuardada(GameSession partida, String detalle) {
            if (guardador.isEnSegundoPlano()) {   // guardando en el momento lo apunta limpiarSiTerminada()
                registrar(textoNoGuardada(partida, detalle));
            }
        }
    };

    // Constructores
    /**
     * Crea una sala que guarda cada partida en el momento en que termina (así la usan los tests).
     *
     * @param repositorio los datos de los jugadores registrados
     */
    public Sala(RepositorioJugadores repositorio) {
        this(repositorio, GuardadorPartidas.inmediato(repositorio));
    }

    /**
     * @param repositorio los datos de los jugadores registrados
     * @param guardador   quien guarda las partidas terminadas (el servidor usa uno en segundo plano)
     */
    public Sala(RepositorioJugadores repositorio, GuardadorPartidas guardador) {
        this.repositorio = repositorio;
        this.guardador = guardador;
    }

    // Metodos
    /**
     * Intenta entrar con un nombre y una contraseña (si el jugador no existe, se registra).
     * Si lo consigue, recibe LOGIN_OK y todos reciben las listas actualizadas;
     * si no, recibe LOGIN_ERROR con el motivo.
     * <p>
     * Este método NO es synchronized a propósito: comprobar la contraseña es lento (PBKDF2,
     * pensado para serlo) y, si se hiciera dentro del cerrojo, todas las partidas se quedarían
     * paradas mientras alguien entra. Por eso se hace en tres pasos: una comprobación rápida
     * con el cerrojo, el login en el repositorio sin él (el repositorio admite varios hilos)
     * y el alta en la sala otra vez con el cerrojo.
     *
     * @return true si ha entrado
     */
    public boolean entrar(Participante p, String nombre, String contrasena) {
        if (!puedeIntentarEntrar(p, nombre)) {
            return false;
        }
        if (!intentosFallidos.permitido(p.getDireccion())) {
            p.enviar(new Mensaje(Comando.LOGIN_ERROR, "Demasiadas contraseñas incorrectas. Espera un minuto."));
            registrar(nombre + ": intento bloqueado, demasiadas contraseñas incorrectas desde " + p.getDireccion());
            return false;
        }
        ResultadoLogin resultado;
        try {
            resultado = repositorio.login(nombre, contrasena);   // lo lento, fuera del cerrojo
        } catch (ErrorBaseDatos e) {
            p.enviar(new Mensaje(Comando.LOGIN_ERROR, MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD en el login de " + nombre + ": " + e.getDetalle());
            return false;
        }
        return completarEntrada(p, nombre, resultado);
    }

    /** Primer paso de entrar(): el nombre es válido y nadie está conectado con él. */
    private synchronized boolean puedeIntentarEntrar(Participante p, String nombre) {
        if (!Protocol.esNombreValido(nombre)) {
            p.enviar(new Mensaje(Comando.LOGIN_ERROR, "El nombre debe tener de 1 a "
                    + Protocol.LONGITUD_MAXIMA_NOMBRE + " letras, números o '_'."));
            return false;
        }
        if (eliminando.contains(nombre)) {
            p.enviar(new Mensaje(Comando.LOGIN_ERROR,
                    "El servidor está eliminando a ese jugador. Vuelve a intentarlo."));
            return false;
        }
        return comprobarQueNoEstaConectado(p, nombre);
    }

    /**
     * Último paso de entrar(): con la contraseña ya comprobada, lo da de alta en la sala.
     * Vuelve a mirar si está conectado, porque mientras se comprobaba la contraseña
     * (sin el cerrojo) ha podido entrar otro cliente con el mismo nombre.
     */
    private synchronized boolean completarEntrada(Participante p, String nombre, ResultadoLogin resultado) {
        if (resultado == ResultadoLogin.CONTRASENA_INCORRECTA) {
            intentosFallidos.apuntar(p.getDireccion());
            p.enviar(new Mensaje(Comando.LOGIN_ERROR, "La contraseña no es correcta."));
            anotar(nombre + ": contraseña incorrecta (desde " + p.getDireccion() + ")");
            return false;
        }
        if (!comprobarQueNoEstaConectado(p, nombre)) {
            return false;
        }
        conectados.put(nombre, p);
        p.enviar(new Mensaje(Comando.LOGIN_OK, nombre));
        GameSession pendiente = recuperarPartida(p, nombre);
        if (resultado == ResultadoLogin.REGISTRADO) {
            p.enviar(new Mensaje(Comando.INFO, "Bienvenido: te has registrado como jugador nuevo."));
            anotar(nombre + " se ha registrado y ha entrado (desde " + p.getDireccion() + ")");
        } else {
            anotar(nombre + " ha entrado (desde " + p.getDireccion() + ")");
        }
        if (pendiente != null) {
            // Antes de las listas, para que en ellas ya aparezca jugando
            pendiente.volver(nombre, p);
            anotar(nombre + " vuelve a la partida " + pendiente.getId());
        }
        enviarListas();
        avisarOyente();
        return true;
    }

    /**
     * Si a quien entra se le estaba esperando en una partida, anula el plazo y lo apunta otra
     * vez en ella (aún sin enviarle nada).
     *
     * @return la partida a la que vuelve, o null si no se le esperaba en ninguna
     */
    private GameSession recuperarPartida(Participante p, String nombre) {
        Ausencia ausencia = ausentes.remove(nombre);
        if (ausencia == null) {
            return null;
        }
        ausencia.plazo.cancel(false);
        ubicacion.put(p, ausencia.partida);
        return ausencia.partida;
    }

    /**
     * Un bot residente entra en la sala (registrándose la primera vez). Como entrar(), pero sin
     * comprobar el nombre (el de los bots lleva un carácter que LOGIN no admite, así nadie puede
     * hacerse pasar por ellos) ni limitar intentos. Usa el repositorio: no se llama con el cerrojo.
     *
     * @return true si ha entrado
     */
    public boolean entrarComoBot(BotResidente bot, String nombre, String secreto) {
        synchronized (this) {
            if (!comprobarQueNoEstaConectado(bot, nombre)) {
                return false;
            }
        }
        ResultadoLogin resultado;
        try {
            resultado = repositorio.login(nombre, secreto);
        } catch (ErrorBaseDatos e) {
            registrar("Error de BBDD al entrar el bot " + nombre + ": " + e.getDetalle());
            return false;
        }
        synchronized (this) {
            if (!completarEntrada(bot, nombre, resultado)) {
                return false;
            }
            bots.add(bot);
            return true;
        }
    }

    /** Si ya hay alguien conectado con ese nombre, se lo dice a p y devuelve false. */
    private boolean comprobarQueNoEstaConectado(Participante p, String nombre) {
        if (conectados.containsKey(nombre)) {
            p.enviar(new Mensaje(Comando.LOGIN_ERROR, "Ese jugador ya está conectado."));
            anotar(nombre + ": ya estaba conectado (intento desde " + p.getDireccion() + ")");
            return false;
        }
        return true;
    }

    /** Apunta una línea en el registro del oyente, con el cerrojo (para llamarlo desde fuera de él). */
    private synchronized void registrar(String texto) {
        anotar(texto);
    }

    /**
     * Apunta una línea en el registro: va al fichero del servidor y al oyente (la ventana).
     * Hay que llamarlo con el cerrojo cogido; no espera al disco (ver RegistroServidor).
     */
    private void anotar(String texto) {
        LOG.info(texto);
        oyente.registrar(texto);
    }

    /**
     * Procesa un mensaje de alguien que ya ha entrado. Las consultas a la base de datos y el
     * latido se atienden sin el cerrojo (no cambian nada de la sala); todo lo demás, con él.
     *
     * @throws IllegalArgumentException si al mensaje le faltan campos o tienen mal formato
     */
    public void procesar(Participante p, Mensaje m) {
        switch (m.getComando()) {
            case STATS -> enviarEstadisticas(p);
            case RANKING -> enviarRanking(p);
            case HISTORY -> enviarHistorial(p);
            case REPLAY -> enviarRepeticion(p, m.getEntero(0));
            case QUICK -> buscarRival(p, m);
            case PING -> p.enviar(new Mensaje(Comando.PONG));
            case PONG, BYE -> { }   // PONG no necesita respuesta; BYE lo atiende el ClientHandler
            default -> procesarConCerrojo(p, m);
        }
    }

    /** Los mensajes que cambian la sala o una partida: de uno en uno. */
    private synchronized void procesarConCerrojo(Participante p, Mensaje m) {
        GameSession partida = ubicacion.get(p);
        switch (m.getComando()) {
            case CREATE -> crearPartida(p, m.getEntero(0), m.getDecimal(1), m.getCampo(2), leerTiempo(m),
                    m.getNumeroCampos() > 6 ? m.getEntero(6) : 0);
            case JOIN -> unirse(p, m.getEntero(0), false);
            case WATCH -> unirse(p, m.getEntero(0), true);
            case LEAVE -> dejarPartida(p);
            case REMATCH -> pedirRevancha(p);
            case CHALLENGE -> retar(p, m);
            case CHALLENGE_ACCEPT -> aceptarReto(p, m.getCampo(0));
            case CHALLENGE_DECLINE -> rechazarReto(p, m.getCampo(0));
            case QUICK_CANCEL -> dejarDeBuscar(p);
            case MOVE, PASS, RESIGN, MARK, ACCEPT, RESUME, UNDO, UNDO_DECLINE -> accionDePartida(p, m);
            case CHAT -> chat(p, partida, m.getResto(0));
            case LOGIN -> p.enviar(error("Ya has entrado."));
            default -> p.enviar(error("Ese mensaje no lo puede enviar un cliente: " + m.getComando()));
        }
        avisarOyente();
    }

    /**
     * A alguien se le ha cortado la conexión. Si estaba jugando, no pierde todavía: se le
     * espera el plazo de reconexión y, si vuelve a entrar a tiempo, sigue con su partida;
     * solo si no vuelve pierde por DESCONEXION. Todos reciben las listas actualizadas.
     */
    public synchronized void salir(Participante p) {
        salir(p, false);
    }

    /**
     * Alguien se ha ido a propósito (ha cerrado el programa: BYE). Si estaba jugando, pierde
     * por DESCONEXION en el momento, sin plazo para volver.
     */
    public synchronized void despedir(Participante p) {
        salir(p, true);
    }

    private void salir(Participante p, boolean aProposito) {
        GameSession partida = ubicacion.remove(p);
        if (partida != null && !aProposito && plazoReconexionS > 0 && partida.ausentar(p, plazoReconexionS)) {
            String nombre = p.getNombre();
            ausentes.put(nombre, new Ausencia(partida, p,
                    planificador.programar(plazoReconexionS * 1000L, () -> plazoAgotado(nombre))));
            anotar(nombre + " ha perdido la conexión en la partida " + partida.getId()
                    + ": se le esperan " + plazoReconexionS + " s");
        } else if (partida != null) {
            partida.salir(p, true);
            limpiarSiTerminada(partida);
        }
        conectados.remove(p.getNombre(), p);
        yaNoEstaLibre(p.getNombre());
        mensajesChat.olvidar(p.getNombre());
        anotar(p.getNombre() + " se ha desconectado");
        enviarListas();
        avisarOyente();
    }

    /**
     * Elimina un jugador registrado. No se puede eliminar a quien está conectado: se quedaría
     * jugando sin estadísticas y sus resultados no se guardarían.
     *
     * @param nombre el jugador
     * @return true si se ha eliminado; false si está conectado o no existía
     * @throws ErrorBaseDatos si MySQL no responde (la ventana lo avisa)
     */
    public boolean eliminarJugador(String nombre) {
        // Como todo lo que usa la BBDD, en tres pasos: el borrado va sin el cerrojo. Mientras
        // dura, el nombre queda apartado para que nadie entre con él a mitad.
        synchronized (this) {
            if (conectados.containsKey(nombre) || ausentes.containsKey(nombre) || !eliminando.add(nombre)) {
                return false;
            }
        }
        boolean eliminado = false;
        try {
            eliminado = repositorio.eliminar(nombre);
        } finally {
            synchronized (this) {
                eliminando.remove(nombre);
                if (eliminado) {
                    anotar("Jugador eliminado: " + nombre);
                }
            }
        }
        return eliminado;
    }

    /** El jugador desconectado no ha vuelto a tiempo: pierde por DESCONEXION. Lo ejecuta el Planificador. */
    private void plazoAgotado(String nombre) {
        Ausencia ausencia = ausentes.remove(nombre);
        if (ausencia == null) {
            return;   // ha vuelto, o la partida ha terminado antes
        }
        darPorPerdida(ausencia);
        enviarListas();
        avisarOyente();
    }

    /** Termina por DESCONEXION la partida de alguien a quien ya no se espera. */
    private void darPorPerdida(Ausencia ausencia) {
        ausencia.plazo.cancel(false);
        ausencia.partida.salir(ausencia.quien, true);
        limpiarSiTerminada(ausencia.partida);
    }

    /** Envía al oyente la foto actual de la sala. */
    private void avisarOyente() {
        Map<String, String> estados = new LinkedHashMap<>();
        for (Map.Entry<String, Participante> entrada : conectados.entrySet()) {
            estados.put(entrada.getKey(), getEstadoJugador(entrada.getValue()));
        }
        List<ResumenPartida> fotos = new ArrayList<>();
        boolean conTableros = oyente.conTableros();
        for (GameSession g : partidas.values()) {
            fotos.add(ResumenPartida.de(g, conTableros));
        }
        oyente.salaCambiada(estados, fotos);
    }

    /**
     * Lee de CREATE el tiempo con el que se quiere jugar: tres campos opcionales detrás del
     * color (segundos de tiempo principal, segundos de cada periodo de byo-yomi y número de
     * periodos). Si no vienen, la partida no tiene límite. Detrás puede venir un séptimo campo,
     * el hándicap.
     *
     * @throws IllegalArgumentException si vienen a medias, no son números o se pasan del máximo
     */
    private static ControlTiempo leerTiempo(Mensaje m) {
        return leerTiempo(m, 3);
    }

    /** Como leerTiempo(m), pero diciendo en qué posición empiezan los tres campos del tiempo. */
    private static ControlTiempo leerTiempo(Mensaje m, int desde) {
        if (m.getNumeroCampos() <= desde) {
            return ControlTiempo.SIN_LIMITE;
        }
        int principal = m.getEntero(desde);
        int byoyomi = m.getEntero(desde + 1);
        int periodos = m.getEntero(desde + 2);
        if (principal > Protocol.TIEMPO_PRINCIPAL_MAXIMO_S || byoyomi > Protocol.BYOYOMI_MAXIMO_S
                || periodos > Protocol.PERIODOS_MAXIMOS) {
            throw new IllegalArgumentException("El tiempo pedido es demasiado largo.");
        }
        return new ControlTiempo(principal, byoyomi, periodos);
    }

    /**
     * Vuelve a programar la caída de bandera de una partida: cuando a quien tiene el turno se
     * le acabe el tiempo, pierde aunque no envíe nada. Hay que llamarlo cada vez que cambia
     * de quién corre el tiempo (y al terminar la partida, para anular la tarea).
     */
    private void programarBandera(GameSession partida) {
        ScheduledFuture<?> anterior = banderas.remove(partida.getId());
        if (anterior != null) {
            anterior.cancel(false);
        }
        long ms = partida.getMsHastaCaer();
        if (ms < 0) {
            return;   // sin límite, en el recuento o terminada
        }
        banderas.put(partida.getId(), planificador.programar(ms, () -> caerBandera(partida)));
    }

    /** Ha llegado la hora en la que debía acabarse el tiempo de alguien. La ejecuta el Planificador, con el cerrojo. */
    private void caerBandera(GameSession partida) {
        banderas.remove(partida.getId());
        if (partida.comprobarTiempo()) {
            limpiarSiTerminada(partida);
            enviarListas();
            avisarOyente();
        } else {
            programarBandera(partida);   // el reloj va un pelo por detrás: se vuelve a mirar al llegar
        }
    }

    private void crearPartida(Participante p, int tamano, double komi, String color, ControlTiempo tiempo,
                              int handicap) {
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
            return;
        }
        Piedra colorCreador;
        if (color.equals(Protocol.COLOR_AZAR)) {
            colorCreador = azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA;
        } else {
            colorCreador = Piedra.valueOf(color);   // si no es un color, IllegalArgumentException
        }
        yaNoEstaLibre(p.getNombre());
        GameSession partida = abrirPartida(p, tamano, komi, tiempo, handicap, colorCreador);
        p.enviar(new Mensaje(Comando.INFO, "Partida " + partida.getId() + " creada. Esperando rival..."));
        anotar("Partida " + partida.getId() + " creada por " + p.getNombre() + " ("
                + tamano + "x" + tamano + ", komi " + Protocol.formatearDecimal(komi)
                + (tiempo.tieneLimite() ? ", " + tiempo : "")
                + (handicap > 0 ? ", " + handicap + " piedras de ventaja" : "") + ")");
        enviarListas();
    }

    /** JOIN (como jugador) o WATCH (como espectador). */
    private void unirse(Participante p, int id, boolean comoEspectador) {
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
            return;
        }
        GameSession partida = partidas.get(id);
        if (partida == null) {
            p.enviar(error("No existe la partida " + id + "."));
            return;
        }
        boolean dentro = comoEspectador ? partida.mirar(p) : partida.unir(p);
        if (dentro) {
            yaNoEstaLibre(p.getNombre());
            ubicacion.put(p, partida);
            if (comoEspectador) {
                anotar(p.getNombre() + " mira la partida " + id);
            } else {
                anotar("Partida " + id + " empieza: " + partida.getNombreNegras() + " (negras) contra "
                        + partida.getNombreBlancas() + " (blancas)");
            }
            programarBandera(partida);
            enviarListas();
        }
    }

    /** Crea una partida a la espera de rival, con el siguiente número, y apunta en ella a su creador. */
    private GameSession abrirPartida(Participante creador, int tamano, double komi, ControlTiempo tiempo,
                                     int handicap, Piedra colorCreador) {
        GameSession partida = new GameSession(siguienteId, tamano, komi, tiempo, handicap, creador, colorCreador,
                guardador);
        partida.setOyenteGuardado(oyenteGuardado);
        siguienteId++;
        partidas.put(partida.getId(), partida);
        ubicacion.put(creador, partida);
        return partida;
    }

    /**
     * REMATCH: quien acaba de terminar una partida pide jugar otra igual contra el mismo rival,
     * con los colores cambiados. El rival recibe REMATCH con su nombre; cuando la piden los
     * dos, la partida empieza (los dos reciben START).
     */
    private void pedirRevancha(Participante p) {
        String nombre = p.getNombre();
        Revancha revancha = revanchas.get(nombre);
        if (revancha == null) {
            p.enviar(error("No hay ninguna partida de la que pedir la revancha."));
            return;
        }
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
            return;
        }
        String nombreRival = revancha.negras.equals(nombre) ? revancha.blancas : revancha.negras;
        Participante rival = conectados.get(nombreRival);
        if (rival == null || ubicacion.containsKey(rival) || revanchas.get(nombreRival) != revancha) {
            olvidarRevancha(nombre);
            p.enviar(error(nombreRival + " ya no está disponible para la revancha."));
            return;
        }
        if (!revancha.piden.add(nombre)) {
            p.enviar(new Mensaje(Comando.INFO, "Ya has pedido la revancha. Esperando a " + nombreRival + "..."));
            return;
        }
        if (revancha.piden.size() < 2) {
            rival.enviar(new Mensaje(Comando.REMATCH, nombre));
            p.enviar(new Mensaje(Comando.INFO, "Revancha pedida. Esperando a " + nombreRival + "..."));
            anotar(nombre + " pide la revancha a " + nombreRival);
            return;
        }
        // La piden los dos: quien llevaba blancas pasa a llevar negras. Con hándicap no se cambian
        // los colores: la ventaja es para el jugador más flojo, que sigue siendo el mismo
        String nombreNegras = revancha.handicap > 0 ? revancha.negras : revancha.blancas;
        Participante nuevasNegras = nombreNegras.equals(nombre) ? p : rival;
        Participante nuevasBlancas = nuevasNegras == p ? rival : p;
        empezarPartida(nuevasNegras, nuevasBlancas, Piedra.NEGRA, revancha.tamano, revancha.komi, revancha.tiempo,
                revancha.handicap, "revancha");
    }

    /**
     * Ese jugador se va, o empieza a jugar o a mirar una partida: se olvidan su revancha
     * pendiente, los retos que haya hecho o le hayan hecho y su sitio en la cola de partida rápida.
     */
    private void yaNoEstaLibre(String nombre) {
        olvidarRevancha(nombre);
        retos.remove(nombre);
        // A quien le había retado se le dice que ya no puede ser, como si lo hubiera rechazado
        retos.values().removeIf(reto -> {
            if (!reto.retado.equals(nombre)) {
                return false;
            }
            Participante retador = conectados.get(reto.retador);
            if (retador != null) {
                retador.enviar(new Mensaje(Comando.CHALLENGE_DECLINE, nombre));
            }
            return true;
        });
        cola.quitar(nombre);
        ajustarRepasoCola();
    }

    /**
     * CHALLENGE|rival|tamaño|komi|color|tiempo (3 campos, opcional)|hándicap (opcional): reta a
     * un jugador de la sala. El rival recibe CHALLENGE con las mismas opciones y el nombre de
     * quien le reta en lugar del suyo; el color es siempre el que quiere quien reta.
     */
    private void retar(Participante p, Mensaje m) {
        String nombreRival = m.getCampo(0);
        int tamano = m.getEntero(1);
        double komi = m.getDecimal(2);
        String color = m.getCampo(3);
        ControlTiempo tiempo = leerTiempo(m, 4);
        int handicap = m.getNumeroCampos() > 7 ? m.getEntero(7) : 0;
        GameSession.comprobarOpciones(tamano, komi, handicap);
        if (!color.equals(Protocol.COLOR_AZAR)) {
            Piedra.valueOf(color);   // si no es un color, IllegalArgumentException
        }
        Participante rival = conectados.get(nombreRival);
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
        } else if (nombreRival.equals(p.getNombre())) {
            p.enviar(error("No puedes retarte a ti mismo."));
        } else if (rival == null) {
            p.enviar(error(nombreRival + " no está conectado."));
        } else if (ubicacion.containsKey(rival)) {
            p.enviar(error(nombreRival + " está en una partida."));
        } else {
            retos.put(p.getNombre(), new Reto(p.getNombre(), nombreRival, tamano, komi, color, tiempo, handicap));
            rival.enviar(new Mensaje(Comando.CHALLENGE, p.getNombre(), String.valueOf(tamano),
                    Protocol.formatearDecimal(komi), color, String.valueOf(tiempo.getPrincipalS()),
                    String.valueOf(tiempo.getByoyomiS()), String.valueOf(tiempo.getPeriodos()),
                    String.valueOf(handicap)));
            p.enviar(new Mensaje(Comando.INFO, "Has retado a " + nombreRival + ". Esperando su respuesta..."));
            anotar(p.getNombre() + " reta a " + nombreRival);
        }
    }

    /** CHALLENGE_ACCEPT|retador: el retado acepta y la partida empieza (los dos reciben START). */
    private void aceptarReto(Participante p, String nombreRetador) {
        Reto reto = retos.get(nombreRetador);
        Participante retador = conectados.get(nombreRetador);
        if (reto == null || !reto.retado.equals(p.getNombre()) || retador == null) {
            p.enviar(error("Ese reto ya no está disponible."));
            return;
        }
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
            return;
        }
        Piedra colorRetador = reto.color.equals(Protocol.COLOR_AZAR)
                ? (azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA) : Piedra.valueOf(reto.color);
        empezarPartida(retador, p, colorRetador, reto.tamano, reto.komi, reto.tiempo, reto.handicap, "reto");
    }

    /** CHALLENGE_DECLINE|retador: el retado no quiere jugar; quien retó recibe CHALLENGE_DECLINE con su nombre. */
    private void rechazarReto(Participante p, String nombreRetador) {
        Reto reto = retos.get(nombreRetador);
        if (reto == null || !reto.retado.equals(p.getNombre())) {
            return;   // ya no existía: no hay nada que rechazar
        }
        retos.remove(nombreRetador);
        Participante retador = conectados.get(nombreRetador);
        if (retador != null) {
            retador.enviar(new Mensaje(Comando.CHALLENGE_DECLINE, p.getNombre()));
        }
    }

    /**
     * Crea una partida entre dos jugadores que están libres y la empieza en el momento
     * (un reto aceptado o una pareja de la partida rápida). Los dos reciben START.
     *
     * @param primero      uno de los jugadores
     * @param segundo      el otro
     * @param colorPrimero el color del primero
     * @param origen       de dónde sale la partida, para el registro ("reto", "partida rápida")
     */
    private void empezarPartida(Participante primero, Participante segundo, Piedra colorPrimero, int tamano,
                                double komi, ControlTiempo tiempo, int handicap, String origen) {
        yaNoEstaLibre(primero.getNombre());
        yaNoEstaLibre(segundo.getNombre());
        GameSession partida = abrirPartida(primero, tamano, komi, tiempo, handicap, colorPrimero);
        partida.unir(segundo);
        ubicacion.put(segundo, partida);
        programarBandera(partida);
        anotar("Partida " + partida.getId() + " empieza (" + origen + "): " + partida.getNombreNegras()
                + " (negras) contra " + partida.getNombreBlancas() + " (blancas)");
        enviarListas();
    }

    /**
     * QUICK|tamaño|tiempo (3 campos, opcional): partida rápida. El jugador entra en la cola y el
     * servidor le busca un rival de Elo parecido que quiera lo mismo. Como hay que leer su Elo
     * de la base de datos, se atiende sin el cerrojo y solo se coge para apuntarlo en la cola.
     */
    private void buscarRival(Participante p, Mensaje m) {
        int tamano = m.getEntero(0);
        ControlTiempo tiempo = leerTiempo(m, 1);
        GameSession.comprobarOpciones(tamano, Protocol.KOMI_PARTIDA_RAPIDA, 0);
        int elo;
        try {
            elo = repositorio.getEstadisticas(p.getNombre()).map(Estadisticas::getElo).orElse(Estadisticas.ELO_INICIAL);
        } catch (ErrorBaseDatos e) {
            p.enviar(error(MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD al leer el Elo de " + p.getNombre() + ": " + e.getDetalle());
            return;
        }
        apuntarEnLaCola(p, elo, tamano, tiempo);
    }

    /** Segundo paso de buscarRival(), ya con el cerrojo. */
    private synchronized void apuntarEnLaCola(Participante p, int elo, int tamano, ControlTiempo tiempo) {
        if (conectados.get(p.getNombre()) != p) {
            return;   // se ha ido mientras se leía su Elo
        }
        if (ubicacion.containsKey(p)) {
            p.enviar(error("Ya estás en una partida."));
            return;
        }
        cola.apuntar(p.getNombre(), elo, tamano, tiempo);
        p.enviar(new Mensaje(Comando.INFO, "Buscando rival para una partida rápida de " + tamano + "x" + tamano
                + (tiempo.tieneLimite() ? " (" + tiempo + ")" : "") + "..."));
        anotar(p.getNombre() + " busca partida rápida (Elo " + elo + ")");
        repasarCola();
        ajustarRepasoCola();
        avisarOyente();
    }

    /** QUICK_CANCEL: deja de buscar rival. */
    private void dejarDeBuscar(Participante p) {
        if (cola.quitar(p.getNombre())) {
            p.enviar(new Mensaje(Comando.INFO, "Has dejado de buscar partida rápida."));
        }
        ajustarRepasoCola();
    }

    /**
     * A quien lleva esperando más de la cuenta en la partida rápida le empareja con el bot libre
     * de Elo más parecido. Sin bots libres, sigue esperando.
     */
    private void emparejarConBots() {
        for (ColaEmparejamiento.Espera e : cola.getEsperando()) {
            if (cola.getEsperaMs(e) < esperaAntesDeBotMs) {
                break;   // van por orden de llegada: los siguientes llevan aún menos
            }
            BotResidente mejor = null;
            for (BotResidente bot : bots) {
                boolean libre = conectados.get(bot.getNombre()) == bot && !ubicacion.containsKey(bot);
                if (libre && (mejor == null
                        || Math.abs(eloDe(bot) - e.getElo()) < Math.abs(eloDe(mejor) - e.getElo()))) {
                    mejor = bot;
                }
            }
            Participante humano = conectados.get(e.getNombre());
            if (mejor == null || humano == null) {
                continue;
            }
            anotar(e.getNombre() + " lleva " + cola.getEsperaMs(e) / 1000 + " s esperando: juega contra "
                    + mejor.getNombre());
            empezarPartida(humano, mejor, azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA, e.getTamano(),
                    Protocol.KOMI_PARTIDA_RAPIDA, e.getTiempo(), 0, "partida rápida contra un bot");
        }
    }

    private static int eloDe(BotResidente bot) {
        return bot.getElo() == 0 ? Estadisticas.ELO_INICIAL : bot.getElo();
    }

    /**
     * Cambia lo que se espera en la partida rápida antes de jugar contra un bot (los tests usan poco).
     *
     * @param ms la espera
     */
    public synchronized void setEsperaAntesDeBot(long ms) {
        this.esperaAntesDeBotMs = ms;
    }

    /** Empieza las partidas de todas las parejas que se puedan formar ahora en la cola. */
    private void repasarCola() {
        for (ColaEmparejamiento.Espera[] pareja : cola.emparejar()) {
            Participante primero = conectados.get(pareja[0].getNombre());
            Participante segundo = conectados.get(pareja[1].getNombre());
            if (primero == null || segundo == null) {
                continue;   // no debería pasar: quien se va sale de la cola
            }
            empezarPartida(primero, segundo, azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA,
                    pareja[0].getTamano(), Protocol.KOMI_PARTIDA_RAPIDA, pareja[0].getTiempo(), 0, "partida rápida");
        }
        emparejarConBots();
    }

    /**
     * Mientras haya alguien en la cola, una tarea la repasa cada segundo (el margen de Elo que
     * se admite crece con la espera); cuando se vacía, la tarea se anula.
     */
    private void ajustarRepasoCola() {
        if (cola.getTamano() > 0 && repasoCola == null) {
            repasoCola = planificador.repetir(REPASO_COLA_MS, () -> {
                repasarCola();
                ajustarRepasoCola();
            });
        } else if (cola.getTamano() == 0 && repasoCola != null) {
            repasoCola.cancel(false);
            repasoCola = null;
        }
    }

    /** Ese jugador ya no puede pedir (ni recibir) la revancha de su última partida; su rival tampoco. */
    private void olvidarRevancha(String nombre) {
        Revancha revancha = revanchas.remove(nombre);
        if (revancha != null) {
            revanchas.remove(revancha.negras, revancha);
            revanchas.remove(revancha.blancas, revancha);
        }
    }

    private void dejarPartida(Participante p) {
        GameSession partida = ubicacion.remove(p);
        if (partida == null) {
            p.enviar(error("No estás en ninguna partida."));
            return;
        }
        partida.salir(p, false);
        limpiarSiTerminada(partida);
        enviarListas();
    }

    /** MOVE, PASS, RESIGN, MARK, ACCEPT, RESUME, UNDO y UNDO_DECLINE: se pasan a la partida en la que esté. */
    private void accionDePartida(Participante p, Mensaje m) {
        GameSession partida = ubicacion.get(p);
        if (partida == null) {
            p.enviar(error("No estás en ninguna partida."));
            return;
        }
        String estadoAntes = partida.getEstadoTexto();
        switch (m.getComando()) {
            case MOVE -> partida.jugar(p, m.getEntero(0), m.getEntero(1));
            case PASS -> partida.pasar(p);
            case RESIGN -> partida.abandonar(p);
            case MARK -> partida.marcar(p, m.getEntero(0), m.getEntero(1));
            case ACCEPT -> partida.aceptar(p);
            case RESUME -> partida.reanudar(p);
            case UNDO -> partida.deshacer(p);
            case UNDO_DECLINE -> partida.rechazarDeshacer(p);
            default -> throw new IllegalStateException("No es una acción de partida: " + m.getComando());
        }
        programarBandera(partida);
        if (limpiarSiTerminada(partida) || !partida.getEstadoTexto().equals(estadoAntes)) {
            enviarListas();
        }
    }

    /**
     * Si la partida ha terminado, la quita y devuelve a la sala a todos los que estaban en ella.
     *
     * @return true si la ha quitado
     */
    private boolean limpiarSiTerminada(GameSession partida) {
        if (!partida.estaTerminada()) {
            return false;
        }
        for (Participante q : partida.getParticipantes()) {
            ubicacion.remove(q);
        }
        partidas.remove(partida.getId());
        if (!partida.getMotivoFin().isEmpty()) {   // se ha jugado (no se canceló sin rival): se puede pedir revancha
            Revancha revancha = new Revancha(partida);
            revanchas.put(partida.getNombreNegras(), revancha);
            revanchas.put(partida.getNombreBlancas(), revancha);
        }
        programarBandera(partida);   // terminada: solo anula la tarea pendiente
        // Si se esperaba a alguien en ella, ya no hay partida a la que volver
        ausentes.values().removeIf(a -> {
            if (a.partida == partida) {
                a.plazo.cancel(false);
            }
            return a.partida == partida;
        });
        anotar(describirFinal(partida));
        // Guardando en el momento ya se sabe si ha fallado; en segundo plano avisará oyenteGuardado
        if (!partida.getErrorAlGuardar().isEmpty()) {
            anotar(textoNoGuardada(partida, partida.getErrorAlGuardar()));
        }
        return true;
    }

    private static String textoNoGuardada(GameSession partida, String detalle) {
        return "No se pudo guardar la partida " + partida.getId() + ": " + detalle;
    }

    /**
     * Tras guardarse una partida en segundo plano, envía sus estadísticas nuevas a los dos
     * jugadores: si las pidieron antes de que se guardara, las que tienen son las antiguas.
     * Lo llama el hilo guardador, sin el cerrojo.
     */
    private void enviarEstadisticasNuevas(GameSession partida) {
        for (String nombre : List.of(partida.getNombreNegras(), partida.getNombreBlancas())) {
            Participante p = buscarConectado(nombre);
            if (p != null) {
                enviarEstadisticas(p);
            }
        }
    }

    /** @return quien está conectado con ese nombre, o null si no hay nadie */
    private synchronized Participante buscarConectado(String nombre) {
        return conectados.get(nombre);
    }


    /** Un reto pendiente de respuesta: quién reta, a quién y con qué opciones. */
    private static final class Reto {
        private final String retador;
        private final String retado;
        private final int tamano;
        private final double komi;
        private final String color;   // el que quiere quien reta: NEGRA, BLANCA o AZAR
        private final ControlTiempo tiempo;
        private final int handicap;

        private Reto(String retador, String retado, int tamano, double komi, String color, ControlTiempo tiempo,
                     int handicap) {
            this.retador = retador;
            this.retado = retado;
            this.tamano = tamano;
            this.komi = komi;
            this.color = color;
            this.tiempo = tiempo;
            this.handicap = handicap;
        }
    }

    /** Los datos de una partida terminada que hacen falta para repetirla, y quién ha pedido ya la revancha. */
    private static final class Revancha {
        private final String negras;
        private final String blancas;
        private final int tamano;
        private final double komi;
        private final ControlTiempo tiempo;
        private final int handicap;
        private final java.util.Set<String> piden = new java.util.HashSet<>();

        private Revancha(GameSession partida) {
            this.negras = partida.getNombreNegras();
            this.blancas = partida.getNombreBlancas();
            this.tamano = partida.getTamano();
            this.komi = partida.getEstado().getKomi();
            this.tiempo = partida.getControlTiempo();
            this.handicap = partida.getEstado().getHandicap();
        }
    }

    /** Un jugador desconectado al que se espera: su partida, su conexión muerta y la tarea del plazo. */
    private static final class Ausencia {
        private final GameSession partida;
        private final Participante quien;
        private final ScheduledFuture<?> plazo;

        private Ausencia(GameSession partida, Participante quien, ScheduledFuture<?> plazo) {
            this.partida = partida;
            this.quien = quien;
            this.plazo = plazo;
        }
    }

    /** Texto del registro para una partida que acaba de terminar. */
    private static String describirFinal(GameSession partida) {
        String texto = "Partida " + partida.getId();
        if (partida.getMotivoFin().isEmpty()) {
            return texto + " cancelada: el creador se fue sin rival";
        }
        Piedra ganador = partida.getEstado().getGanador();
        if (ganador == Piedra.VACIA) {
            return texto + " terminada en empate (" + partida.getMotivoFin() + ")";
        }
        String nombre = ganador == Piedra.NEGRA ? partida.getNombreNegras() : partida.getNombreBlancas();
        return texto + " terminada: gana " + nombre + " (" + partida.getMotivoFin() + ")";
    }

    /**
     * CHAT: va a la partida en la que esté o, si no está en ninguna, a la sala.
     * Se rechazan los mensajes demasiado largos y a quien escribe demasiados seguidos.
     */
    private void chat(Participante p, GameSession partida, String texto) {
        if (texto.length() > Protocol.LONGITUD_MAXIMA_CHAT) {
            p.enviar(error("El mensaje es demasiado largo (máximo " + Protocol.LONGITUD_MAXIMA_CHAT + " caracteres)."));
            return;
        }
        if (!mensajesChat.intentar(p.getNombre())) {
            p.enviar(error("Estás escribiendo demasiado rápido. Espera un momento."));
            return;
        }
        if (partida != null && partida.estaCompleta()) {   // esperando rival: sigue en la sala
            partida.chat(p, texto);
        } else {
            chatSala(p, texto);
        }
    }

    /** El chat de la sala lo reciben los que están en la sala (también quien espera rival). */
    private void chatSala(Participante p, String texto) {
        Mensaje m = new Mensaje(Comando.CHAT, p.getNombre(), texto);
        for (Participante q : conectados.values()) {
            if (estaEnLaSala(q)) {
                q.enviar(m);
            }
        }
    }

    /**
     * @return true si q ve la sala: no está en ninguna partida, o ha creado una y aún espera
     *         rival (su ventana de partida no se abre hasta que llega START)
     */
    private boolean estaEnLaSala(Participante q) {
        GameSession partida = ubicacion.get(q);
        return partida == null || !partida.estaCompleta();
    }

    /** STATS. Como todas las consultas, se atiende sin el cerrojo: solo usa el repositorio. */
    private void enviarEstadisticas(Participante p) {
        Optional<Estadisticas> datos;
        try {
            datos = repositorio.getEstadisticas(p.getNombre());
        } catch (ErrorBaseDatos e) {
            p.enviar(error(MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD al leer las estadísticas de " + p.getNombre() + ": " + e.getDetalle());
            return;
        }
        if (datos.isEmpty()) {
            p.enviar(error("No hay estadísticas tuyas: el servidor te ha eliminado."));
            return;
        }
        Estadisticas e = datos.get();
        p.enviar(new Mensaje(Comando.STATS, String.valueOf(e.getPartidas()), String.valueOf(e.getGanadas()),
                String.valueOf(e.getPerdidas()), String.valueOf(e.getEmpatadas()), String.valueOf(e.getElo())));
    }

    private void enviarRanking(Participante p) {
        List<Estadisticas> ranking;
        try {
            ranking = repositorio.ranking();
        } catch (ErrorBaseDatos e) {
            p.enviar(error(MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD al leer el ranking: " + e.getDetalle());
            return;
        }
        List<List<String>> filas = new ArrayList<>();
        for (Estadisticas e : ranking) {
            filas.add(List.of(e.getNombre(), String.valueOf(e.getPartidas()), String.valueOf(e.getGanadas()),
                    String.valueOf(e.getElo())));
        }
        p.enviar(new Mensaje(Comando.RANKING, Protocol.unirLista(filas)));
    }

    /** HISTORY: las últimas partidas de quien lo pide, de la más reciente a la más antigua. */
    private void enviarHistorial(Participante p) {
        List<PartidaHistorial> partidas;
        try {
            partidas = repositorio.historial(p.getNombre(), Protocol.MAXIMO_HISTORIAL);
        } catch (ErrorBaseDatos e) {
            p.enviar(error(MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD al leer el historial de " + p.getNombre() + ": " + e.getDetalle());
            return;
        }
        List<List<String>> elementos = new ArrayList<>();
        for (PartidaHistorial partida : partidas) {
            elementos.add(partida.aElemento());
        }
        p.enviar(new Mensaje(Comando.HISTORY, Protocol.unirLista(elementos)));
    }

    /** REPLAY: una partida terminada con todos sus movimientos, para verla de nuevo. */
    private void enviarRepeticion(Participante p, int id) {
        Optional<Repeticion> repeticion;
        try {
            repeticion = repositorio.getRepeticion(id);
        } catch (ErrorBaseDatos e) {
            p.enviar(error(MENSAJE_BBDD_CAIDA));
            registrar("Error de BBDD al leer la partida " + id + ": " + e.getDetalle());
            return;
        }
        if (repeticion.isEmpty()) {
            p.enviar(error("No existe la partida " + id + "."));
            return;
        }
        p.enviar(repeticion.get().aMensaje());
    }

    /** Envía a todos los conectados la lista de jugadores (PLAYERS) y la de partidas (GAMES). */
    private void enviarListas() {
        List<List<String>> jugadores = new ArrayList<>();
        for (Map.Entry<String, Participante> entrada : conectados.entrySet()) {
            jugadores.add(List.of(entrada.getKey(), getEstadoJugador(entrada.getValue())));
        }
        List<List<String>> lista = new ArrayList<>();
        for (GameSession g : partidas.values()) {
            ControlTiempo tiempo = g.getControlTiempo();
            lista.add(List.of(String.valueOf(g.getId()), g.getNombreNegras(), g.getNombreBlancas(),
                    String.valueOf(g.getTamano()), g.getEstadoTexto(), String.valueOf(tiempo.getPrincipalS()),
                    String.valueOf(tiempo.getByoyomiS()), String.valueOf(tiempo.getPeriodos()),
                    String.valueOf(g.getEstado().getHandicap())));
        }
        Mensaje mensajeJugadores = new Mensaje(Comando.PLAYERS, Protocol.unirLista(jugadores));
        Mensaje mensajePartidas = new Mensaje(Comando.GAMES, Protocol.unirLista(lista));
        for (Participante q : conectados.values()) {
            q.enviar(mensajeJugadores);
            q.enviar(mensajePartidas);
        }
    }

    /** SALA, JUGANDO o MIRANDO. */
    private String getEstadoJugador(Participante p) {
        GameSession partida = ubicacion.get(p);
        if (partida == null) {
            return Protocol.ESTADO_SALA;
        }
        return partida.getColor(p) == Piedra.VACIA ? Protocol.ESTADO_MIRANDO : Protocol.ESTADO_JUGANDO;
    }

    private static Mensaje error(String texto) {
        return new Mensaje(Comando.ERROR, texto);
    }

    /**
     * Indica quién debe enterarse de los cambios. Recibe enseguida la foto actual.
     *
     * @param oyente normalmente, la ventana del servidor
     */
    public synchronized void setOyente(SalaListener oyente) {
        this.oyente = oyente;
        avisarOyente();
    }

    /**
     * Anula las tareas programadas de la sala (relojes, plazos...). Lo llama el servidor al
     * detenerse; después la sala ya no se puede usar.
     */
    public void cerrar() {
        synchronized (this) {
            // A quien se estuviera esperando ya no va a poder volver: su partida termina ahora y se guarda
            for (Ausencia ausencia : new ArrayList<>(ausentes.values())) {
                if (ausentes.containsValue(ausencia)) {   // otra de la misma partida ya la ha quitado
                    darPorPerdida(ausencia);
                }
            }
            ausentes.clear();
        }
        planificador.cerrar();   // sin el cerrojo: no hay que esperar a nadie
    }

    /**
     * Cambia el plazo que se da a un jugador desconectado para volver a su partida.
     *
     * @param segundos el plazo; 0 = no se espera: pierde en cuanto se corta la conexión
     */
    public synchronized void setPlazoReconexion(int segundos) {
        this.plazoReconexionS = segundos;
    }

    // Getters
    public RepositorioJugadores getRepositorio() {
        return repositorio;
    }

    /** @return los nombres de los jugadores conectados, en orden de llegada */
    public synchronized List<String> getNombresConectados() {
        return new ArrayList<>(conectados.keySet());
    }

    /** @return los bots residentes de la sala (una copia de la lista) */
    public synchronized List<BotResidente> getBots() {
        return new ArrayList<>(bots);
    }

    /** @return las partidas abiertas (una copia de la lista) */
    public synchronized List<GameSession> getPartidas() {
        return new ArrayList<>(partidas.values());
    }

    /** @return el planificador de la sala: sus tareas se ejecutan con el cerrojo de la sala cogido */
    Planificador getPlanificador() {
        return planificador;
    }
}
