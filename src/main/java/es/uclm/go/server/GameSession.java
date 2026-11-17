package es.uclm.go.server;

import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Reloj;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioJugadores;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Una partida en el servidor: los dos jugadores, los espectadores y el estado del juego.
 * Valida cada acción con GoRules (el servidor es la autoridad) y envía a cada participante
 * los mensajes del protocolo. No es segura entre hilos por sí sola: la Sala la usa siempre
 * dentro de su cerrojo, así que nunca hay dos hilos dentro a la vez.
 * <p>
 * Al terminar entrega la partida a un GuardadorPartidas, que puede guardarla más tarde y
 * desde otro hilo: por eso lo único que se toca al conocer el resultado del guardado es
 * errorAlGuardar (volatile) y una copia de la lista de participantes.
 */
public final class GameSession {

    /** Quien quiere saber cómo ha ido el guardado de esta partida (la Sala). */
    public interface OyenteGuardado {

        /** La partida ya está guardada: las estadísticas de los jugadores han cambiado. */
        void partidaGuardada(GameSession partida);

        /**
         * La partida no se ha podido guardar.
         *
         * @param detalle el motivo, para el registro del servidor
         */
        void partidaNoGuardada(GameSession partida, String detalle);
    }

    // Constantes
    private static final double KOMI_MAXIMO = 50;

    // Atributos
    private final int id;
    private GameState estado;
    /** Las posiciones de antes de cada jugada y cada pase, para poder deshacer. */
    private final Deque<GameState> anteriores = new ArrayDeque<>();
    /** Quién ha pedido deshacer y espera respuesta (VACIA si nadie). */
    private Piedra pideDeshacer = Piedra.VACIA;
    private final GuardadorPartidas guardador;
    /** El tiempo de los dos jugadores. Si la partida no tiene límite, nunca cae nadie. */
    private final Reloj reloj;
    private Participante negras;      // null mientras falte el rival
    private Participante blancas;     // null mientras falte el rival
    /**
     * Los nombres de los jugadores ("" mientras falte). Se guardan aparte porque el asiento es
     * del jugador, no de su conexión: si se le corta y vuelve con otra, sigue siendo el mismo.
     */
    private String nombreNegras = "";
    private String nombreBlancas = "";
    private final List<Participante> espectadores = new ArrayList<>();
    /** Mensajes que cambian el estado (MOVED, PASSED, SCORING, RESUMED), para quien llega a mitad. */
    private final List<Mensaje> historial = new ArrayList<>();
    private final Set<Point> muertas = new HashSet<>();
    private boolean aceptaNegras;
    private boolean aceptaBlancas;
    private boolean cancelada;        // el creador se fue antes de que llegara el rival
    private String motivoFin = "";    // PUNTOS, ABANDONO, TIEMPO o DESCONEXION al terminar
    /** Colocar, pasar y abandonar, en orden, para guardarlos en la BBDD al terminar. */
    private final List<Movimiento> movimientos = new ArrayList<>();
    private LocalDateTime inicio;     // null mientras falte el rival
    private long ultimaAccionNs;      // System.nanoTime() del inicio o del último movimiento
    /** Por qué no se pudo guardar la partida, o "" si se guardó. Lo escribe el hilo que guarda. */
    private volatile String errorAlGuardar = "";
    /** A quién avisar del resultado del guardado. Por defecto, a nadie. */
    private OyenteGuardado oyenteGuardado = new OyenteGuardado() {
        @Override
        public void partidaGuardada(GameSession partida) {
        }

        @Override
        public void partidaNoGuardada(GameSession partida, String detalle) {
        }
    };

    // Constructores
    /**
     * Crea una partida a la espera de rival.
     *
     * @param id            el número de la partida
     * @param tamano        9, 13 o 19
     * @param komi          entre 0 y 50, en múltiplos de 0.5
     * @param creador       quien la crea
     * @param colorCreador  NEGRA o BLANCA (el AZAR ya lo ha resuelto la Sala)
     * @param repositorio   donde se apunta el resultado al terminar (en el momento, sin esperar)
     * @throws IllegalArgumentException si el tamaño, el komi o el color no son válidos
     */
    public GameSession(int id, int tamano, double komi, Participante creador, Piedra colorCreador,
                       RepositorioJugadores repositorio) {
        this(id, tamano, komi, creador, colorCreador, GuardadorPartidas.inmediato(repositorio));
    }

    /**
     * Crea una partida a la espera de rival.
     *
     * @param guardador quien guarda la partida al terminar (el del servidor lo hace en segundo plano)
     * @throws IllegalArgumentException si el tamaño, el komi o el color no son válidos
     */
    public GameSession(int id, int tamano, double komi, Participante creador, Piedra colorCreador,
                       GuardadorPartidas guardador) {
        this(id, tamano, komi, ControlTiempo.SIN_LIMITE, creador, colorCreador, guardador);
    }

    /**
     * Crea una partida con límite de tiempo, a la espera de rival.
     *
     * @param tiempo el tiempo con el que se juega (ControlTiempo.SIN_LIMITE si no hay límite)
     * @throws IllegalArgumentException si el tamaño, el komi o el color no son válidos
     */
    public GameSession(int id, int tamano, double komi, ControlTiempo tiempo, Participante creador,
                       Piedra colorCreador, GuardadorPartidas guardador) {
        this(id, tamano, komi, tiempo, 0, creador, colorCreador, guardador);
    }

    /**
     * Crea una partida con límite de tiempo y hándicap, a la espera de rival.
     *
     * @param handicap las piedras de ventaja de las negras: 0 (ninguna) o de 2 a 9
     * @throws IllegalArgumentException si el tamaño, el komi, el hándicap o el color no son válidos
     */
    public GameSession(int id, int tamano, double komi, ControlTiempo tiempo, int handicap, Participante creador,
                       Piedra colorCreador, GuardadorPartidas guardador) {
        this(id, tamano, komi, handicap, new Reloj(tiempo), creador, colorCreador, guardador);
    }

    /**
     * Igual que el anterior, pero eligiendo de dónde sale la hora del reloj (los tests usan una falsa).
     *
     * @param ahoraMs la hora, en milisegundos
     */
    GameSession(int id, int tamano, double komi, ControlTiempo tiempo, LongSupplier ahoraMs,
                Participante creador, Piedra colorCreador, GuardadorPartidas guardador) {
        this(id, tamano, komi, 0, new Reloj(tiempo, ahoraMs), creador, colorCreador, guardador);
    }

    private GameSession(int id, int tamano, double komi, int handicap, Reloj reloj, Participante creador,
                        Piedra colorCreador, GuardadorPartidas guardador) {
        comprobarOpciones(tamano, komi, handicap);
        if (colorCreador == Piedra.NEGRA) {
            negras = creador;
            nombreNegras = creador.getNombre();
        } else if (colorCreador == Piedra.BLANCA) {
            blancas = creador;
            nombreBlancas = creador.getNombre();
        } else {
            throw new IllegalArgumentException("El color del creador debe ser NEGRA o BLANCA.");
        }
        this.id = id;
        this.estado = new GameState(tamano, komi, handicap);   // comprueba el hándicap
        this.guardador = guardador;
        this.reloj = reloj;
    }

    // Metodos
    /**
     * Comprueba las opciones de una partida antes de crearla.
     *
     * @throws IllegalArgumentException si el tamaño, el komi o el hándicap no son válidos
     */
    public static void comprobarOpciones(int tamano, double komi, int handicap) {
        if (tamano != 9 && tamano != 13 && tamano != 19) {
            throw new IllegalArgumentException("El tablero debe ser de 9, 13 o 19.");
        }
        if (komi < 0 || komi > KOMI_MAXIMO || komi * 2 != Math.rint(komi * 2)) {
            throw new IllegalArgumentException("El komi debe estar entre 0 y 50, en múltiplos de 0.5.");
        }
        if (!es.uclm.go.common.model.Handicap.esValido(handicap)) {
            throw new IllegalArgumentException("El hándicap debe ser 0 o de 2 a 9 piedras.");
        }
    }

    /**
     * Un segundo jugador se une como rival. Si se puede, los dos reciben START.
     *
     * @param p quien se une
     * @return true si se ha unido; si no, p recibe un ERROR
     */
    public boolean unir(Participante p) {
        if (estaCompleta() || estaTerminada()) {
            p.enviar(error("La partida ya no admite jugadores."));
            return false;
        }
        if (p == negras || p == blancas) {
            p.enviar(error("Ya estás en esta partida."));
            return false;
        }
        if (negras == null) {
            negras = p;
            nombreNegras = p.getNombre();
        } else {
            blancas = p;
            nombreBlancas = p.getNombre();
        }
        inicio = LocalDateTime.now();
        ultimaAccionNs = System.nanoTime();
        negras.enviar(start(Piedra.NEGRA.name()));
        blancas.enviar(start(Piedra.BLANCA.name()));
        reloj.arrancar(estado.getTurno());
        difundirReloj();
        return true;
    }

    /**
     * Alguien empieza a mirar la partida. Recibe START, todas las jugadas hechas y,
     * si está en recuento, las piedras marcadas y quién ha aceptado.
     *
     * @param p quien quiere mirar
     * @return true si puede mirarla; si no, p recibe un ERROR
     */
    public boolean mirar(Participante p) {
        if (!estaCompleta() || estaTerminada()) {
            p.enviar(error("Esa partida no se puede mirar ahora."));
            return false;
        }
        if (getColor(p) != Piedra.VACIA || espectadores.contains(p)) {
            p.enviar(error("Ya estás en esta partida."));
            return false;
        }
        espectadores.add(p);
        ponerAlDia(p, Protocol.ROL_ESPECTADOR);
        return true;
    }

    /**
     * A un jugador se le ha cortado la conexión en mitad de la partida: no pierde todavía. Los
     * demás reciben AWAY con el plazo que tiene para volver; su reloj, si lo hay, sigue corriendo.
     *
     * @param p        quien se ha desconectado
     * @param segundos el plazo que se le da para volver
     * @return true si se le espera; false si no es un jugador de una partida en marcha
     */
    public boolean ausentar(Participante p, int segundos) {
        Piedra color = getColor(p);
        if (color == Piedra.VACIA || !estaCompleta() || estaTerminada()) {
            return false;
        }
        difundir(new Mensaje(Comando.AWAY, color.name(), String.valueOf(segundos)));
        return true;
    }

    /**
     * Un jugador al que se le esperaba vuelve con una conexión nueva: ocupa su asiento (se le
     * reconoce por el nombre), recibe la partida entera como quien llega a mirar y los demás
     * reciben BACK.
     *
     * @param nombre su nombre (su conexión nueva puede no tenerlo todavía: está entrando)
     * @param nuevo  su conexión nueva
     * @return true si ha vuelto; false si no es jugador de esta partida o ya ha terminado
     */
    public boolean volver(String nombre, Participante nuevo) {
        if (!estaCompleta() || estaTerminada()) {
            return false;
        }
        Piedra color;
        if (nombreNegras.equals(nombre)) {
            color = Piedra.NEGRA;
            negras = nuevo;
        } else if (nombreBlancas.equals(nombre)) {
            color = Piedra.BLANCA;
            blancas = nuevo;
        } else {
            return false;
        }
        ponerAlDia(nuevo, color.name());
        Mensaje aviso = new Mensaje(Comando.BACK, color.name());
        for (Participante q : getParticipantes()) {
            if (q != nuevo) {
                q.enviar(aviso);
            }
        }
        return true;
    }

    /**
     * Envía a quien llega con la partida empezada (un espectador, o un jugador que vuelve) todo
     * lo necesario para verla como los demás: START, las jugadas hechas, el recuento si lo hay
     * y el reloj de este momento.
     *
     * @param papel NEGRA, BLANCA o ESPECTADOR: lo que dirá su START
     */
    private void ponerAlDia(Participante p, String papel) {
        p.enviar(start(papel));
        for (Mensaje m : historial) {
            p.enviar(m);
        }
        if (estado.getFase() == Fase.RECUENTO) {
            p.enviar(mensajeMuertas());
            if (aceptaNegras) {
                p.enviar(new Mensaje(Comando.ACCEPTED, Piedra.NEGRA.name()));
            }
            if (aceptaBlancas) {
                p.enviar(new Mensaje(Comando.ACCEPTED, Piedra.BLANCA.name()));
            }
        }
        if (tieneLimiteDeTiempo()) {
            p.enviar(mensajeReloj());
        }
    }

    /**
     * Un jugador coloca una piedra. Si es legal, todos reciben MOVED; si no, solo él recibe INVALID.
     */
    public void jugar(Participante p, int x, int y) {
        Piedra color = comprobarJugador(p);
        if (color == Piedra.VACIA || comprobarTiempo()) {
            return;
        }
        GameState antes = estado.copiar();
        ResultadoJugada r = GoRules.jugar(estado, color, new Point(x, y));
        if (!r.esValida()) {
            p.enviar(new Mensaje(Comando.INVALID, r.getTipo().name()));
            return;
        }
        anteriores.push(antes);
        rechazarDeshacer();   // jugar es no conceder lo que pidió el rival
        movimientos.add(Movimiento.colocar(movimientos.size() + 1, color, new Point(x, y),
                r.getCapturadas().size(), medirTiempo()));
        anotarYDifundir(new Mensaje(Comando.MOVED, color.name(), String.valueOf(x), String.valueOf(y)));
        reloj.pulsar();
        difundirReloj();
    }

    /** Un jugador pasa. Todos reciben PASSED y, si es el segundo pase seguido, SCORING. */
    public void pasar(Participante p) {
        Piedra color = comprobarJugador(p);
        if (color == Piedra.VACIA || comprobarTiempo()) {
            return;
        }
        GameState antes = estado.copiar();
        ResultadoJugada r = GoRules.pasar(estado, color);
        if (!r.esValida()) {
            p.enviar(new Mensaje(Comando.INVALID, r.getTipo().name()));
            return;
        }
        anteriores.push(antes);
        rechazarDeshacer();
        movimientos.add(Movimiento.pase(movimientos.size() + 1, color, medirTiempo()));
        anotarYDifundir(new Mensaje(Comando.PASSED, color.name()));
        reloj.pulsar();
        if (estado.getFase() == Fase.RECUENTO) {
            reloj.parar();   // durante el recuento no corre el tiempo de nadie
            muertas.clear();
            aceptaNegras = false;
            aceptaBlancas = false;
            anotarYDifundir(new Mensaje(Comando.SCORING));
        }
        difundirReloj();
    }

    /**
     * En el recuento, un jugador marca (o desmarca) como muerto el grupo de esa casilla.
     * Todos reciben la lista completa de muertas y se anulan las aceptaciones.
     */
    public void marcar(Participante p, int x, int y) {
        if (!comprobarRecuento(p)) {
            return;
        }
        Point punto = new Point(x, y);
        Board tablero = estado.getTablero();
        if (!tablero.dentro(punto) || tablero.get(punto) == Piedra.VACIA) {
            p.enviar(error("Ahí no hay ninguna piedra que marcar."));
            return;
        }
        Set<Point> grupo = tablero.grupo(punto).getPiedras();
        if (muertas.contains(punto)) {
            muertas.removeAll(grupo);
        } else {
            muertas.addAll(grupo);
        }
        aceptaNegras = false;
        aceptaBlancas = false;
        difundir(mensajeMuertas());
    }

    /**
     * En el recuento, un jugador acepta las piedras marcadas. Cuando aceptan los dos,
     * se calcula la puntuación y la partida termina por PUNTOS.
     */
    public void aceptar(Participante p) {
        if (!comprobarRecuento(p)) {
            return;
        }
        Piedra color = getColor(p);
        if (color == Piedra.NEGRA) {
            aceptaNegras = true;
        } else {
            aceptaBlancas = true;
        }
        difundir(new Mensaje(Comando.ACCEPTED, color.name()));
        if (aceptaNegras && aceptaBlancas) {
            Score puntos = GoRules.finalizarRecuento(estado, muertas);
            terminar(Protocol.MOTIVO_PUNTOS, puntos);
        }
    }

    /** En el recuento, un jugador no está de acuerdo y pide seguir jugando. Todos reciben RESUMED. */
    public void reanudar(Participante p) {
        if (!comprobarRecuento(p)) {
            return;
        }
        GoRules.reanudar(estado);
        muertas.clear();
        aceptaNegras = false;
        aceptaBlancas = false;
        anotarYDifundir(new Mensaje(Comando.RESUMED));
        reloj.arrancar(estado.getTurno());
        difundirReloj();
    }

    /**
     * UNDO. Si lo envía quien acaba de jugar, pide deshacer su última jugada (o pase) y el rival
     * recibe UNDO con su color. Si lo envía el rival mientras está pedido, lo concede: la jugada
     * se deshace, todos reciben UNDONE y vuelve a tocarle a quien lo pidió.
     */
    public void deshacer(Participante p) {
        Piedra color = comprobarJugador(p);
        if (color == Piedra.VACIA) {
            return;
        }
        if (pideDeshacer == color.opuesta()) {
            concederDeshacer();
            return;
        }
        if (estado.getFase() != Fase.JUGANDO || !ultimaAccionEsDe(color)) {
            p.enviar(error("Solo puedes pedir deshacer tu última jugada, antes de que juegue tu rival."));
            return;
        }
        if (pideDeshacer == color) {
            p.enviar(new Mensaje(Comando.INFO, "Ya lo has pedido. Esperando respuesta..."));
            return;
        }
        pideDeshacer = color;
        Participante rival = color == Piedra.NEGRA ? blancas : negras;
        rival.enviar(new Mensaje(Comando.UNDO, color.name()));
        p.enviar(new Mensaje(Comando.INFO, "Has pedido deshacer tu última jugada. Esperando respuesta..."));
    }

    /** UNDO_DECLINE: el rival no quiere deshacer. */
    public void rechazarDeshacer(Participante p) {
        Piedra color = getColor(p);
        if (color != Piedra.VACIA && pideDeshacer == color.opuesta()) {
            rechazarDeshacer();
        }
    }

    /** Si había una petición de deshacer, queda rechazada y quien la hizo recibe UNDO_DECLINE. */
    private void rechazarDeshacer() {
        if (pideDeshacer == Piedra.VACIA) {
            return;
        }
        Participante quien = pideDeshacer == Piedra.NEGRA ? negras : blancas;
        pideDeshacer = Piedra.VACIA;
        quien.enviar(new Mensaje(Comando.UNDO_DECLINE));
    }

    /** El rival concede: se vuelve a la posición de antes de la última jugada de quien lo pidió. */
    private void concederDeshacer() {
        Piedra color = pideDeshacer;
        pideDeshacer = Piedra.VACIA;
        estado = anteriores.pop();
        historial.remove(historial.size() - 1);       // su MOVED o PASSED: quien llegue ya no lo verá
        movimientos.remove(movimientos.size() - 1);   // y no se guarda en la BBDD
        difundir(new Mensaje(Comando.UNDONE, color.name()));
        reloj.arrancar(color);                        // le vuelve a tocar: corre su tiempo
        difundirReloj();
    }

    /** @return true si lo último que se ha hecho en la partida es una jugada o un pase de ese color */
    private boolean ultimaAccionEsDe(Piedra color) {
        if (historial.isEmpty() || anteriores.isEmpty()) {
            return false;
        }
        Mensaje ultimo = historial.get(historial.size() - 1);
        return (ultimo.getComando() == Comando.MOVED || ultimo.getComando() == Comando.PASSED)
                && ultimo.getCampo(0).equals(color.name());
    }

    /**
     * Mira si a quien tiene el turno se le ha acabado el tiempo y, si es así, termina la
     * partida: pierde por TIEMPO. Lo llama la Sala cuando llega la hora de la caída y la
     * propia partida antes de admitir una jugada (por si llega justo tarde).
     *
     * @return true si la partida ha terminado por tiempo en esta llamada
     */
    public boolean comprobarTiempo() {
        Piedra quien = reloj.getEnMarcha();
        if (estaTerminada() || quien == Piedra.VACIA || !reloj.haCaido(quien)) {
            return false;
        }
        GoRules.abandonar(estado, quien);   // para las reglas es lo mismo: gana el rival
        terminar(Protocol.MOTIVO_TIEMPO, null);
        return true;
    }

    /** Un jugador abandona: gana el rival. Si aún no había rival, la partida se cancela. */
    public void abandonar(Participante p) {
        if (getColor(p) == Piedra.VACIA) {
            p.enviar(error("Solo los jugadores pueden abandonar."));
            return;
        }
        salir(p, false);
    }

    /**
     * Alguien sale de la partida. Un espectador simplemente deja de recibir mensajes.
     * Un jugador pierde por ABANDONO (o por DESCONEXION si se ha cortado la conexión);
     * si aún no había rival, la partida se cancela sin resultado.
     *
     * @param p            quien sale
     * @param desconexion  true si se ha cortado la conexión
     */
    public void salir(Participante p, boolean desconexion) {
        if (espectadores.remove(p)) {
            return;
        }
        Piedra color = getColor(p);
        if (color == Piedra.VACIA || estaTerminada()) {
            return;
        }
        if (!estaCompleta()) {
            cancelada = true;
            return;
        }
        GoRules.abandonar(estado, color);
        movimientos.add(Movimiento.abandono(movimientos.size() + 1, color, medirTiempo()));
        terminar(desconexion ? Protocol.MOTIVO_DESCONEXION : Protocol.MOTIVO_ABANDONO, null);
    }

    /** Un mensaje de chat de la partida, que reciben jugadores y espectadores. */
    public void chat(Participante p, String texto) {
        difundir(new Mensaje(Comando.CHAT, p.getNombre(), texto));
    }

    /**
     * Envía GAME_OVER a todos y entrega la partida al guardador. Si la BBDD falla,
     * la partida termina igual: se avisa a todos con un INFO y el error queda en getErrorAlGuardar().
     *
     * @param motivo PUNTOS, ABANDONO, TIEMPO o DESCONEXION
     * @param puntos la puntuación si termina por PUNTOS; null si no (GAME_OVER lleva 0 y 0)
     */
    private void terminar(String motivo, Score puntos) {
        motivoFin = motivo;
        reloj.parar();
        double puntosNegras = puntos == null ? 0 : puntos.getNegras();
        double puntosBlancas = puntos == null ? 0 : puntos.getBlancas();
        difundir(new Mensaje(Comando.GAME_OVER, estado.getGanador().name(), motivo,
                Protocol.formatearDecimal(puntosNegras), Protocol.formatearDecimal(puntosBlancas)));
        PartidaTerminada datos = new PartidaTerminada(nombreNegras, nombreBlancas,
                estado.getGanador(), motivo, getTamano(), estado.getKomi(), puntos,
                inicio, LocalDateTime.now(), movimientos, reloj.getControl(), estado.getHandicap());
        // El resultado puede llegar más tarde y desde otro hilo: se avisa a los que están ahora
        List<Participante> presentes = getParticipantes();
        guardador.guardar(datos, new GuardadorPartidas.Resultado() {
            @Override
            public void guardada() {
                oyenteGuardado.partidaGuardada(GameSession.this);
            }

            @Override
            public void noGuardada(String detalle) {
                errorAlGuardar = detalle;
                Mensaje aviso = new Mensaje(Comando.INFO, "La partida no se ha podido guardar en la base de datos.");
                for (Participante p : presentes) {
                    p.enviar(aviso);
                }
                oyenteGuardado.partidaNoGuardada(GameSession.this, detalle);
            }
        });
    }

    /** @return los milisegundos desde el movimiento anterior (o desde el inicio), y empieza a contar de nuevo */
    private long medirTiempo() {
        long ahora = System.nanoTime();
        long ms = (ahora - ultimaAccionNs) / 1_000_000;
        ultimaAccionNs = ahora;
        return ms;
    }

    /**
     * Comprueba que p puede hacer una jugada: es jugador y ya hay rival.
     * Si no, le envía un ERROR.
     *
     * @return su color, o VACIA si no puede jugar
     */
    private Piedra comprobarJugador(Participante p) {
        Piedra color = getColor(p);
        if (color == Piedra.VACIA) {
            p.enviar(error("Los espectadores no pueden jugar."));
        } else if (!estaCompleta()) {
            p.enviar(error("Todavía no ha llegado tu rival."));
            return Piedra.VACIA;
        }
        return color;
    }

    /** Comprueba que p es jugador y que la partida está en recuento. Si no, le envía un ERROR. */
    private boolean comprobarRecuento(Participante p) {
        if (getColor(p) == Piedra.VACIA) {
            p.enviar(error("Solo los jugadores participan en el recuento."));
            return false;
        }
        if (estado.getFase() != Fase.RECUENTO) {
            p.enviar(error("La partida no está en el recuento."));
            return false;
        }
        return true;
    }

    /** Guarda el mensaje en el historial y lo envía a todos. */
    private void anotarYDifundir(Mensaje m) {
        historial.add(m);
        difundir(m);
    }

    /** Envía un mensaje a los dos jugadores y a todos los espectadores. */
    private void difundir(Mensaje m) {
        for (Participante p : getParticipantes()) {
            p.enviar(m);
        }
    }

    /** START con los datos de la partida, el papel de quien lo recibe, el tiempo con el que se juega y el hándicap. */
    private Mensaje start(String papel) {
        ControlTiempo tiempo = reloj.getControl();
        return new Mensaje(Comando.START, String.valueOf(id), String.valueOf(getTamano()),
                Protocol.formatearDecimal(estado.getKomi()), getNombreNegras(), getNombreBlancas(), papel,
                String.valueOf(tiempo.getPrincipalS()), String.valueOf(tiempo.getByoyomiS()),
                String.valueOf(tiempo.getPeriodos()), String.valueOf(estado.getHandicap()));
    }

    /** Envía a todos cómo están los relojes ahora. Si la partida no tiene límite, no envía nada. */
    private void difundirReloj() {
        if (tieneLimiteDeTiempo()) {
            difundir(mensajeReloj());
        }
    }

    /**
     * CLOCK: de quién corre el tiempo y, de cada jugador (negras y luego blancas), el tiempo
     * principal que le queda, sus periodos de byo-yomi y lo que marca su reloj, en milisegundos.
     * No se guarda en el historial: a quien llega a mitad se le envía el de ese momento.
     */
    private Mensaje mensajeReloj() {
        return new Mensaje(Comando.CLOCK, reloj.getEnMarcha().name(),
                String.valueOf(reloj.getPrincipalMs(Piedra.NEGRA)), String.valueOf(reloj.getPeriodos(Piedra.NEGRA)),
                String.valueOf(reloj.getRestanteMs(Piedra.NEGRA)),
                String.valueOf(reloj.getPrincipalMs(Piedra.BLANCA)), String.valueOf(reloj.getPeriodos(Piedra.BLANCA)),
                String.valueOf(reloj.getRestanteMs(Piedra.BLANCA)));
    }

    /** DEAD con las piedras marcadas, ordenadas por fila y columna. */
    private Mensaje mensajeMuertas() {
        List<Point> ordenadas = new ArrayList<>(muertas);
        ordenadas.sort(Comparator.comparingInt(Point::getY).thenComparingInt(Point::getX));
        List<List<String>> lista = new ArrayList<>();
        for (Point q : ordenadas) {
            lista.add(List.of(String.valueOf(q.getX()), String.valueOf(q.getY())));
        }
        return new Mensaje(Comando.DEAD, Protocol.unirLista(lista));
    }

    private static Mensaje error(String texto) {
        return new Mensaje(Comando.ERROR, texto);
    }

    /**
     * Indica a quién avisar del resultado del guardado. Hay que llamarlo antes de que termine la partida.
     *
     * @param oyente normalmente, la Sala
     */
    public void setOyenteGuardado(OyenteGuardado oyente) {
        this.oyenteGuardado = oyente;
    }

    // Getters
    public int getId() {
        return id;
    }

    public int getTamano() {
        return estado.getTablero().getTamano();
    }

    /** @return el estado del juego, solo para consultarlo (la GUI del servidor muestra jugada y turno) */
    public GameState getEstado() {
        return estado;
    }

    /** @return el color con el que juega p, o VACIA si no es jugador de esta partida */
    public Piedra getColor(Participante p) {
        if (p == negras) {
            return Piedra.NEGRA;
        }
        if (p == blancas) {
            return Piedra.BLANCA;
        }
        return Piedra.VACIA;
    }

    /** @return true si se juega con límite de tiempo */
    public boolean tieneLimiteDeTiempo() {
        return reloj.getControl().tieneLimite();
    }

    /** @return el tiempo con el que se juega */
    public ControlTiempo getControlTiempo() {
        return reloj.getControl();
    }

    /**
     * @return los milisegundos que faltan para que pierda por tiempo quien tiene el turno;
     *         -1 si ahora no corre el tiempo de nadie o la partida no tiene límite
     */
    public long getMsHastaCaer() {
        return estaTerminada() ? -1 : reloj.msHastaCaer();
    }

    /** @return el nombre de quien juega con negras, o "" si aún no hay */
    public String getNombreNegras() {
        return nombreNegras;
    }

    /** @return el nombre de quien juega con blancas, o "" si aún no hay */
    public String getNombreBlancas() {
        return nombreBlancas;
    }

    /** @return ESPERANDO, JUGANDO o RECUENTO, como se envía en la lista GAMES */
    public String getEstadoTexto() {
        if (!estaCompleta()) {
            return Protocol.PARTIDA_ESPERANDO;
        }
        return estado.getFase() == Fase.RECUENTO ? Protocol.PARTIDA_RECUENTO : Protocol.PARTIDA_JUGANDO;
    }

    /** @return true si ya están los dos jugadores */
    public boolean estaCompleta() {
        return negras != null && blancas != null;
    }

    /** @return true si la partida ha acabado (con resultado o cancelada) y la Sala debe quitarla */
    public boolean estaTerminada() {
        return cancelada || estado.getFase() == Fase.TERMINADA;
    }

    /** @return cómo terminó (PUNTOS, ABANDONO, TIEMPO o DESCONEXION), o "" si no ha terminado o se canceló */
    public String getMotivoFin() {
        return motivoFin;
    }

    /** @return por qué no se pudo guardar la partida, o "" si se guardó (o aún no se sabe) */
    public String getErrorAlGuardar() {
        return errorAlGuardar;
    }

    /** @return los jugadores (los que haya) y los espectadores */
    public List<Participante> getParticipantes() {
        List<Participante> todos = new ArrayList<>();
        if (negras != null) {
            todos.add(negras);
        }
        if (blancas != null) {
            todos.add(blancas);
        }
        todos.addAll(espectadores);
        return todos;
    }
}
