package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Random;

/**
 * Aprende los pesos de los patrones 3x3 (ver Patrones) viendo jugar a IAMonteCarlo contra sí
 * misma. En cada jugada apunta el patrón de todas las jugadas posibles ("visto") y el de la que
 * eligió ("elegido"). Un patrón que se elige mucho más de lo que se ve, suele ser buena jugada.
 * <p>
 * Se ejecuta una sola vez, a mano (tarda unos minutos), y el resultado se guarda en
 * go-core/src/main/resources/ia/patrones.txt, que es lo que lee el nivel Difícil (se lanza desde
 * la carpeta raíz del proyecto):
 * <pre>
 *   java es.uclm.go.common.ia.EntrenadorPatrones [partidas] [simulaciones] [fichero]
 * </pre>
 */
public final class EntrenadorPatrones {

    // Constantes
    private static final int PARTIDAS = 150;
    private static final int SIMULACIONES = 2000;
    private static final String FICHERO = "go-core/src/main/resources/ia/patrones.txt";
    private static final int TAMANO = 9;
    private static final double KOMI = 7.5;
    /** Tiempo "sin límite" para la IA: la para el número de simulaciones. */
    private static final long SIN_LIMITE_MS = 3_600_000;

    // Atributos
    private final int[] vistos = new int[Patrones.CODIGOS];
    private final int[] elegidos = new int[Patrones.CODIGOS];
    private final Random azar;
    private final int simulaciones;
    private int jugadas;

    // Constructores
    /**
     * @param azar         el generador de números aleatorios (con semilla fija se repite)
     * @param simulaciones cuántas simulaciones piensa la IA en cada jugada
     */
    public EntrenadorPatrones(Random azar, int simulaciones) {
        this.azar = azar;
        this.simulaciones = simulaciones;
    }

    // Metodos
    public static void main(String[] args) throws IOException {
        int partidas = args.length > 0 ? Integer.parseInt(args[0]) : PARTIDAS;
        int simulaciones = args.length > 1 ? Integer.parseInt(args[1]) : SIMULACIONES;
        Path fichero = Path.of(args.length > 2 ? args[2] : FICHERO);

        EntrenadorPatrones entrenador = new EntrenadorPatrones(new Random(2026), simulaciones);
        long inicio = System.currentTimeMillis();
        for (int i = 1; i <= partidas; i++) {
            entrenador.jugarPartida();
            System.out.printf("Partida %d de %d (%d jugadas en total, %d s)%n",
                    i, partidas, entrenador.getJugadas(), (System.currentTimeMillis() - inicio) / 1000);
        }
        Path carpeta = fichero.toAbsolutePath().getParent();
        if (carpeta != null) {
            Files.createDirectories(carpeta);
        }
        try (Writer salida = Files.newBufferedWriter(fichero, StandardCharsets.UTF_8)) {
            entrenador.guardar(salida, partidas);
        }
        System.out.println("Guardados " + entrenador.contarPatrones() + " patrones en " + fichero.toAbsolutePath());
    }

    /** Juega una partida de la IA contra sí misma y apunta los patrones de cada jugada. */
    public void jugarPartida() {
        GameState g = new GameState(TAMANO, KOMI);
        IAMonteCarlo ia = new IAMonteCarlo(azar, simulaciones, "Entrenamiento");
        int maximo = TAMANO * TAMANO * 3;
        for (int i = 0; i < maximo && g.getPasesConsecutivos() < 2; i++) {
            Piedra turno = g.getTurno();
            Optional<Point> jugada = ia.decidir(g, SIN_LIMITE_MS);
            if (jugada.isEmpty()) {
                GoRules.pasar(g, turno);
            } else {
                apuntar(TableroRapido.desde(g), jugada.get());
                ResultadoJugada r = GoRules.jugar(g, turno, jugada.get());
                if (r.getTipo() != ResultadoJugada.Tipo.OK) {
                    throw new IllegalStateException("La IA ha propuesto una jugada ilegal: " + jugada.get());
                }
            }
        }
    }

    /** Apunta el patrón de cada jugada posible como visto y el de la elegida como elegido. */
    void apuntar(TableroRapido t, Point elegida) {
        int quien = t.getTurno();
        for (int c = 0; c < t.getCasillas(); c++) {
            if (t.esLegal(c) && !t.esOjo(c, quien)) {
                vistos[Patrones.canonico(Patrones.codigo(t, c, quien))]++;
            }
        }
        int c = t.casilla(elegida.getX(), elegida.getY());
        elegidos[Patrones.canonico(Patrones.codigo(t, c, quien))]++;
        jugadas++;
    }

    /** Escribe los patrones vistos en el formato que lee Patrones.leer. */
    public void guardar(Writer destino, int partidas) {
        PrintWriter salida = new PrintWriter(destino);
        salida.println("# Patrones 3x3 aprendidos por EntrenadorPatrones (" + LocalDate.now() + ")");
        salida.println("# " + partidas + " partidas de " + TAMANO + "x" + TAMANO + " de IAMonteCarlo contra si misma, "
                + simulaciones + " simulaciones por jugada, " + jugadas + " jugadas");
        salida.println("# codigo visto elegido");
        for (int codigo = 0; codigo < Patrones.CODIGOS; codigo++) {
            if (vistos[codigo] > 0) {
                salida.println(codigo + " " + vistos[codigo] + " " + elegidos[codigo]);
            }
        }
        salida.flush();
    }

    /** @return cuántos patrones distintos se han visto */
    public int contarPatrones() {
        int n = 0;
        for (int v : vistos) {
            if (v > 0) {
                n++;
            }
        }
        return n;
    }

    // Getters
    public int getJugadas() {
        return jugadas;
    }
}
