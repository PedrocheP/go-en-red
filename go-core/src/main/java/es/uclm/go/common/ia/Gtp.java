package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.model.ScoreCalculator;
import es.uclm.go.common.protocol.VersionPrograma;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * La IA por GTP (Go Text Protocol), el protocolo estándar con el que hablan los programas de
 * Go: lee órdenes por la entrada estándar y contesta por la salida. Así se puede enfrentar a
 * GNU Go para medir su fuerza (por ejemplo con gogui-twogtp) o usarla desde Sabaki.
 * <p>
 * Se arranca con {@code java -cp ... es.uclm.go.common.ia.Gtp [segundos por jugada] [hilos] [experta]}:
 * sin «experta» juega el nivel Difícil; con él, la red neuronal (en 9x9; en otros tamaños, Difícil).
 * Cada respuesta empieza por "=" (bien) o "?" (error) y termina con una línea en blanco.
 */
public final class Gtp {

    // Constantes
    private static final String NOMBRE = "Go en red (UCLM)";
    private static final String VERSION = VersionPrograma.get();
    private static final String LETRAS = "ABCDEFGHJKLMNOPQRST";   // sin I, como en GTP
    private static final List<String> ORDENES = List.of("protocol_version", "name", "version", "known_command",
            "list_commands", "quit", "boardsize", "clear_board", "komi", "play", "genmove", "showboard",
            "final_score", "undo");
    private static final int SIMULACIONES_MUERTAS = 1000;

    // Atributos
    private final JugadorIA ia;
    private final long tiempoMs;
    private int tamano = 19;
    private double komi = 7.5;
    private GameState estado = new GameState(tamano, komi);
    private final java.util.Deque<GameState> anteriores = new java.util.ArrayDeque<>();

    // Constructores
    /**
     * @param tiempoMs cuánto piensa cada jugada
     * @param hilos    cuántos hilos usa
     */
    public Gtp(long tiempoMs, int hilos) {
        this(tiempoMs, new IAMonteCarlo(new Random(), Integer.MAX_VALUE, NOMBRE, Patrones.aprendidos(), hilos,
                hilos > 1));
    }

    /**
     * @param tiempoMs cuánto piensa cada jugada
     * @param ia       la IA que juega
     */
    public Gtp(long tiempoMs, JugadorIA ia) {
        this.tiempoMs = tiempoMs;
        this.ia = ia;
    }

    // Metodos
    /** Punto de entrada: segundos por jugada (por defecto 3), hilos (por defecto, los del juego) y nivel. */
    public static void main(String[] args) throws IOException {
        double segundos = args.length > 0 ? Double.parseDouble(args[0]) : 3;
        int hilos = args.length > 1 ? Integer.parseInt(args[1]) : IAMonteCarlo.HILOS_POR_DEFECTO;
        PrintStream salida = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        long tiempo = (long) (segundos * 1000);
        Gtp gtp = args.length > 2 && args[2].equals("experta") ? new Gtp(tiempo, IAPuct.experta(hilos))
                : new Gtp(tiempo, hilos);
        gtp.atender(new InputStreamReader(System.in, StandardCharsets.UTF_8), salida);
    }

    /**
     * Atiende órdenes hasta "quit" o hasta que se acabe la entrada.
     *
     * @param entrada de dónde leer las órdenes
     * @param salida  dónde escribir las respuestas
     */
    public void atender(Reader entrada, PrintStream salida) throws IOException {
        BufferedReader lector = new BufferedReader(entrada);
        String linea;
        while ((linea = lector.readLine()) != null) {
            String limpia = linea.replaceAll("#.*", "").trim();   // los comentarios no cuentan
            if (limpia.isEmpty()) {
                continue;
            }
            String[] partes = limpia.split("\\s+");
            String id = "";
            int i = 0;
            if (partes[0].matches("\\d+")) {   // número de orden opcional, que se repite en la respuesta
                id = partes[0];
                i = 1;
            }
            if (i >= partes.length) {
                continue;
            }
            String orden = partes[i].toLowerCase(Locale.ROOT);
            String[] argumentos = java.util.Arrays.copyOfRange(partes, i + 1, partes.length);
            try {
                salida.print("=" + id + " " + ejecutar(orden, argumentos) + "\n\n");
            } catch (IllegalArgumentException e) {
                salida.print("?" + id + " " + e.getMessage() + "\n\n");
            }
            salida.flush();
            if (orden.equals("quit")) {
                return;
            }
        }
    }

    /**
     * Ejecuta una orden.
     *
     * @return el texto de la respuesta (sin el "=")
     * @throws IllegalArgumentException con el mensaje de error si la orden no vale
     */
    String ejecutar(String orden, String[] a) {
        return switch (orden) {
            case "protocol_version" -> "2";
            case "name" -> NOMBRE;
            case "version" -> VERSION;
            case "known_command" -> String.valueOf(a.length > 0 && ORDENES.contains(a[0]));
            case "list_commands" -> String.join("\n", ORDENES);
            case "quit" -> "";
            case "boardsize" -> {
                int n = entero(a, 0);
                if (n != 9 && n != 13 && n != 19) {
                    throw new IllegalArgumentException("unacceptable size");
                }
                tamano = n;
                nuevaPartida();
                yield "";
            }
            case "clear_board" -> {
                nuevaPartida();
                yield "";
            }
            case "komi" -> {
                komi = decimal(a, 0);
                nuevaPartida();   // GameState no deja cambiar el komi de una partida ya creada
                yield "";
            }
            case "play" -> {
                jugar(color(a, 0), a.length > 1 ? a[1] : "");
                yield "";
            }
            case "genmove" -> generar(color(a, 0));
            case "undo" -> {
                if (anteriores.isEmpty()) {
                    throw new IllegalArgumentException("cannot undo");
                }
                estado = anteriores.pop();
                yield "";
            }
            case "showboard" -> "\n" + estado.getTablero();
            case "final_score" -> puntuacion();
            default -> throw new IllegalArgumentException("unknown command");
        };
    }

    private void nuevaPartida() {
        estado = new GameState(tamano, komi);
        anteriores.clear();
    }

    /** play: aplica una jugada (o un pase) de cualquier color, aunque no sea su turno. */
    private void jugar(Piedra color, String vertice) {
        GameState antes = estado.copiar();
        ponerTurno(color);
        if (vertice.equalsIgnoreCase("pass")) {
            GoRules.pasar(estado, color);
        } else {
            ResultadoJugada r = GoRules.jugar(estado, color, aPunto(vertice));
            if (!r.esValida()) {
                estado = antes;
                throw new IllegalArgumentException("illegal move");
            }
        }
        anteriores.push(antes);
    }

    /** genmove: la IA piensa y juega con ese color. */
    private String generar(Piedra color) {
        GameState antes = estado.copiar();
        ponerTurno(color);
        Optional<Point> jugada = ia.decidir(estado, tiempoMs);
        anteriores.push(antes);
        if (jugada.isEmpty()) {
            GoRules.pasar(estado, color);
            return "pass";
        }
        GoRules.jugar(estado, color, jugada.get());
        return aVertice(jugada.get());
    }

    /**
     * GTP permite que juegue cualquier color en cualquier momento; GameState no. Si no le toca,
     * se simula un pase del otro para que le toque (sin que cuente para terminar la partida).
     */
    private void ponerTurno(Piedra color) {
        if (estado.getFase() != GameState.Fase.JUGANDO) {
            GoRules.reanudar(estado);
        }
        if (estado.getTurno() != color) {
            GoRules.pasar(estado, estado.getTurno());
            if (estado.getFase() != GameState.Fase.JUGANDO) {
                GoRules.reanudar(estado);
            }
        }
    }

    /** final_score: "B+12.5", "W+0.5" o "0", con las muertas que estima la IA. */
    private String puntuacion() {
        GameState copia = estado.copiar();
        Set<Point> muertas = EstimadorMuertas.estimar(copia, SIMULACIONES_MUERTAS, new Random());
        Score s = ScoreCalculator.calcular(copia.getTablero(), muertas, copia.getKomi());
        double diferencia = s.getNegras() - s.getBlancas();
        if (diferencia == 0) {
            return "0";
        }
        return (diferencia > 0 ? "B+" : "W+") + String.format(Locale.ROOT, "%.1f", Math.abs(diferencia));
    }

    /** "D4" → (3, filas desde arriba). En GTP la fila 1 es la de abajo. */
    Point aPunto(String vertice) {
        String v = vertice.toUpperCase(Locale.ROOT);
        int x = v.isEmpty() ? -1 : LETRAS.indexOf(v.charAt(0));
        int fila;
        try {
            fila = Integer.parseInt(v.substring(1));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid coordinate");
        }
        if (x < 0 || x >= tamano || fila < 1 || fila > tamano) {
            throw new IllegalArgumentException("invalid coordinate");
        }
        return new Point(x, tamano - fila);
    }

    String aVertice(Point p) {
        return LETRAS.charAt(p.getX()) + String.valueOf(tamano - p.getY());
    }

    private static Piedra color(String[] a, int i) {
        if (a.length <= i) {
            throw new IllegalArgumentException("missing color");
        }
        return switch (a[i].toLowerCase(Locale.ROOT)) {
            case "b", "black" -> Piedra.NEGRA;
            case "w", "white" -> Piedra.BLANCA;
            default -> throw new IllegalArgumentException("invalid color");
        };
    }

    private static int entero(String[] a, int i) {
        try {
            return Integer.parseInt(a[i]);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("syntax error");
        }
    }

    private static double decimal(String[] a, int i) {
        try {
            return Double.parseDouble(a[i]);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("syntax error");
        }
    }

    // Getters
    /** @return la partida tal como la lleva (para los tests) */
    GameState getEstado() {
        return estado;
    }
}
