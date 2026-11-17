package es.uclm.go.server;

import es.uclm.go.common.ia.EstimadorMuertas;
import es.uclm.go.common.ia.IAHeuristica;
import es.uclm.go.common.ia.IAMonteCarlo;
import es.uclm.go.common.ia.IAPuct;
import es.uclm.go.common.ia.JugadorIA;
import es.uclm.go.common.ia.Patrones;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;

/**
 * Un jugador de la IA que vive dentro del servidor: está siempre en la sala, con su cuenta y su
 * Elo, y juega contra quien le rete (acepta cualquier reto si está libre). También lo usa la
 * partida rápida cuando alguien lleva un rato esperando y no aparece ninguna persona.
 * <p>
 * Para la Sala es un Participante más: recibe los mismos mensajes que un cliente y contesta con
 * los mismos comandos. enviar() solo deja el mensaje en una cola (la Sala lo llama con su cerrojo
 * cogido); un hilo propio los atiende y piensa las jugadas fuera del cerrojo. Para no ahogar al
 * servidor, solo unos pocos bots pueden pensar a la vez (un semáforo común a todos).
 */
public final class BotResidente implements Participante {

    /** Los niveles de los bots: su nombre en la sala, su IA y cuánto piensan cada jugada. */
    public enum Nivel {
        FACIL("IA·Fácil", 0),
        NORMAL("IA·Normal", 1000),
        DIFICIL("IA·Difícil", 3000),
        EXPERTA("IA·Experta", 3000);

        private final String nombre;
        private final long tiempoMs;

        Nivel(String nombre, long tiempoMs) {
            this.nombre = nombre;
            this.tiempoMs = tiempoMs;
        }

        /** Una IA nueva de este nivel, con pocos hilos: varios bots pueden pensar a la vez. */
        JugadorIA crearIA() {
            return switch (this) {
                case FACIL -> new IAHeuristica();
                case NORMAL -> new IAMonteCarlo(new Random(), Integer.MAX_VALUE, nombre, Patrones.uniformes(), 2, true);
                case DIFICIL -> new IAMonteCarlo(new Random(), Integer.MAX_VALUE, nombre, Patrones.aprendidos(),
                        2, true);
                case EXPERTA -> IAPuct.experta(2);
            };
        }

        /** @return el nombre del bot en la sala (con un punto medio: ninguna persona puede llamarse así) */
        public String getNombre() {
            return nombre;
        }

        public long getTiempoMs() {
            return tiempoMs;
        }
    }

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(BotResidente.class);
    /**
     * La contraseña de las cuentas de los bots. Puede estar en el código: una persona no puede
     * entrar con sus nombres, porque llevan un carácter que LOGIN no admite.
     */
    static final String SECRETO = "bot-residente-go";
    /** Cuántos bots pueden pensar a la vez en todo el servidor. */
    private static final Semaphore PENSANDO =
            new Semaphore(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    private static final int SIMULACIONES_MUERTAS = 600;
    /** Fracción del tiempo principal que se permite gastar en una jugada, con reloj. */
    private static final int FRACCION_TIEMPO = 30;
    private static final long TIEMPO_MINIMO_MS = 150;

    // Atributos
    private final Nivel nivel;
    private final Sala sala;
    private final JugadorIA ia;
    private final BlockingQueue<Mensaje> buzon = new LinkedBlockingQueue<>();
    private final long tiempoMs;
    private Thread hilo;               // null hasta iniciar()
    private volatile boolean cerrado;
    private volatile int elo;          // el último que ha recibido en STATS (0 si aún no lo sabe)

    // Lo de la partida en curso: solo lo toca el hilo del bot
    private GameState estado;          // null si no está jugando
    private final Deque<GameState> anteriores = new ArrayDeque<>();
    private Piedra miColor = Piedra.VACIA;
    private boolean esperandoMiJugada; // ha enviado MOVE o PASS y aún no le ha llegado la respuesta
    private boolean heMarcado;         // en el recuento, ya ha marcado sus muertas
    private long miRelojMs = -1;       // lo que marca su reloj (-1 = sin límite)
    private long miPrincipalMs;

    // Constructores
    /**
     * @param nivel su nivel (y con él, su nombre)
     * @param sala  la sala en la que vive
     */
    public BotResidente(Nivel nivel, Sala sala) {
        this(nivel, sala, nivel.getTiempoMs());
    }

    /**
     * Igual que el anterior, eligiendo cuánto piensa cada jugada (los tests usan poco).
     */
    BotResidente(Nivel nivel, Sala sala, long tiempoMs) {
        this.nivel = nivel;
        this.sala = sala;
        this.ia = nivel.crearIA();
        this.tiempoMs = tiempoMs;
    }

    // Metodos
    /**
     * Entra en la sala (registrándose la primera vez) y arranca su hilo. Usa el repositorio, así
     * que no debe llamarse con el cerrojo de la Sala.
     *
     * @return true si ha entrado
     */
    public boolean iniciar() {
        hilo = Thread.ofPlatform().daemon().name("Bot " + nivel.getNombre()).start(this::atender);
        if (!sala.entrarComoBot(this, nivel.getNombre(), SECRETO)) {
            cerrar();
            return false;
        }
        enviarASala(new Mensaje(Comando.STATS));   // para saber su Elo
        return true;
    }

    /** Para su hilo. No sale de la sala: es para cuando se cierra el servidor. */
    public void cerrar() {
        cerrado = true;
        Thread h = hilo;
        if (h != null) {
            h.interrupt();
        }
    }

    /** La Sala le envía un mensaje: solo se apunta (la Sala tiene su cerrojo cogido). */
    @Override
    public void enviar(Mensaje mensaje) {
        if (!cerrado) {
            buzon.add(mensaje);
        }
    }

    /** Bucle de su hilo: atiende los mensajes de uno en uno, en orden. */
    private void atender() {
        try {
            while (!cerrado) {
                Mensaje m = buzon.take();
                try {
                    atender(m);
                    // Con el buzón vacío ya sabe todo lo que ha pasado: si le toca, piensa
                    if (buzon.isEmpty()) {
                        pensarSiMeToca();
                    }
                } catch (RuntimeException e) {
                    LOG.error("{} no ha podido atender {}", nivel.getNombre(), m, e);
                }
            }
        } catch (InterruptedException e) {
            // se cierra el servidor
        }
    }

    private void atender(Mensaje m) {
        switch (m.getComando()) {
            case CHALLENGE -> enviarASala(new Mensaje(Comando.CHALLENGE_ACCEPT, m.getCampo(0)));
            case START -> empezar(m);
            case MOVED -> aplicar(Piedra.valueOf(m.getCampo(0)), new Point(m.getEntero(1), m.getEntero(2)));
            case PASSED -> aplicar(Piedra.valueOf(m.getCampo(0)), null);
            case INVALID -> {   // no debería pasar: la IA solo propone jugadas legales; pasa para no bloquear
                esperandoMiJugada = false;
                enviarJugada(Optional.empty());
            }
            case UNDO -> {
                if (!esperandoMiJugada && estado != null && estado.getTurno() == miColor) {
                    enviarASala(new Mensaje(Comando.UNDO));   // se lo concede: un bot no es rencoroso
                }
            }
            case UNDONE -> deshacer();
            case CLOCK -> leerReloj(m);
            case SCORING -> {
                heMarcado = false;
                marcarMuertas();
            }
            case DEAD -> {
                if (heMarcado) {
                    enviarASala(new Mensaje(Comando.ACCEPT));   // acepta las correcciones del rival
                }
            }
            case RESUMED -> {
                if (estado != null) {
                    GoRules.reanudar(estado);
                }
            }
            case REMATCH -> enviarASala(new Mensaje(Comando.REMATCH));
            case GAME_OVER -> terminar();
            case STATS -> elo = m.getEntero(4);
            default -> { }   // listas, chat, avisos...: no le interesan
        }
    }

    /** START: empieza a llevar la partida. */
    private void empezar(Mensaje start) {
        String papel = start.getCampo(5);
        if (papel.equals(Protocol.ROL_ESPECTADOR)) {
            return;
        }
        int handicap = start.getNumeroCampos() > 9 ? start.getEntero(9) : 0;
        estado = new GameState(start.getEntero(1), start.getDecimal(2), handicap);
        anteriores.clear();
        miColor = Piedra.valueOf(papel);
        esperandoMiJugada = false;
        miRelojMs = start.getNumeroCampos() > 8 && (start.getEntero(6) > 0 || start.getEntero(8) > 0) ? 0 : -1;
        LOG.info("{} empieza la partida {} con {}", nivel.getNombre(), start.getCampo(0), miColor);
    }

    /** MOVED o PASSED (p == null): lo aplica a su copia. */
    private void aplicar(Piedra color, Point p) {
        if (estado == null) {
            return;
        }
        anteriores.push(estado.copiar());
        if (p == null) {
            GoRules.pasar(estado, color);
        } else {
            GoRules.jugar(estado, color, p);
        }
        if (color == miColor) {
            esperandoMiJugada = false;
        }
    }

    /** UNDONE: vuelve a la posición anterior (y, si le toca, pensará otra vez). */
    private void deshacer() {
        if (estado == null || anteriores.isEmpty()) {
            return;
        }
        estado = anteriores.pop();
    }

    /** Si es su turno (y no ha jugado ya), piensa y juega. */
    private void pensarSiMeToca() throws InterruptedException {
        if (estado == null || estado.getFase() != GameState.Fase.JUGANDO || estado.getTurno() != miColor
                || esperandoMiJugada) {
            return;
        }
        long tiempo = tiempoParaPensar();
        Optional<Point> jugada;
        PENSANDO.acquire();
        try {
            jugada = ia.decidir(estado.copiar(), tiempo);
        } finally {
            PENSANDO.release();
        }
        if (!buzon.isEmpty() && cambiaLaPartida()) {
            return;   // mientras pensaba ha pasado algo (fin, deshacer...): se atiende antes
        }
        enviarJugada(jugada);
    }

    /** @return true si en el buzón hay algo que cambia la partida y deja vieja la jugada pensada */
    private boolean cambiaLaPartida() {
        for (Mensaje m : buzon) {
            Comando c = m.getComando();
            if (c == Comando.GAME_OVER || c == Comando.UNDONE || c == Comando.START) {
                return true;
            }
        }
        return false;
    }

    private void enviarJugada(Optional<Point> jugada) {
        esperandoMiJugada = true;
        if (jugada.isPresent()) {
            Point p = jugada.get();
            enviarASala(new Mensaje(Comando.MOVE, String.valueOf(p.getX()), String.valueOf(p.getY())));
        } else {
            enviarASala(new Mensaje(Comando.PASS));
        }
    }

    /** Lo que piensa cada jugada: lo de su nivel, pero sin gastarse el reloj. */
    private long tiempoParaPensar() {
        if (miRelojMs < 0) {
            return tiempoMs;
        }
        long disponible = miPrincipalMs > 0 ? miPrincipalMs / FRACCION_TIEMPO : miRelojMs / 2;
        return Math.max(Math.min(TIEMPO_MINIMO_MS, tiempoMs), Math.min(tiempoMs, disponible));
    }

    /** CLOCK: apunta lo que le queda (para no gastárselo pensando). */
    private void leerReloj(Mensaje m) {
        int base = miColor == Piedra.BLANCA ? 4 : 1;
        miPrincipalMs = Long.parseLong(m.getCampo(base));
        miRelojMs = Long.parseLong(m.getCampo(base + 2));
    }

    /** SCORING: marca los grupos que cree muertos y acepta. */
    private void marcarMuertas() {
        if (estado == null) {
            return;
        }
        Set<Point> muertas = EstimadorMuertas.estimar(estado, SIMULACIONES_MUERTAS, new Random());
        Set<Point> marcadas = new java.util.HashSet<>();
        for (Point p : muertas) {
            if (!marcadas.contains(p)) {
                marcadas.addAll(estado.getTablero().grupo(p).getPiedras());   // MARK marca el grupo entero
                enviarASala(new Mensaje(Comando.MARK, String.valueOf(p.getX()), String.valueOf(p.getY())));
            }
        }
        heMarcado = true;
        enviarASala(new Mensaje(Comando.ACCEPT));
    }

    /** GAME_OVER: vuelve a estar libre. */
    private void terminar() {
        estado = null;
        miColor = Piedra.VACIA;
        anteriores.clear();
        enviarASala(new Mensaje(Comando.STATS));   // su Elo ha cambiado (llegará cuando se guarde)
    }

    /** Envía a la Sala como haría un cliente (desde su hilo: coge el cerrojo si hace falta). */
    private void enviarASala(Mensaje m) {
        try {
            sala.procesar(this, m);
        } catch (IllegalArgumentException e) {
            LOG.warn("{}: mensaje no válido {}: {}", nivel.getNombre(), m, e.getMessage());
        }
    }

    // Getters
    @Override
    public String getNombre() {
        return nivel.getNombre();
    }

    @Override
    public String getDireccion() {
        return "bot";
    }

    public Nivel getNivel() {
        return nivel;
    }

    /** @return su Elo, o 0 si aún no lo sabe */
    public int getElo() {
        return elo;
    }
}
