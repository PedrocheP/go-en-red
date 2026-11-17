package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ScoreCalculator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.LongFunction;

/**
 * Torneo automático entre IAs en 9x9 para medir su fuerza con el Elo.
 * <p>
 * Juegan todos contra todos el mismo número de partidas, alternando colores, con el mismo tiempo
 * por jugada y un solo hilo cada IA (las partidas sí van en paralelo, una por núcleo). Al acabar,
 * las piedras muertas las decide EstimadorMuertas y se cuenta por área con komi 7,5.
 * <p>
 * El Elo sale del modelo de Bradley-Terry (la probabilidad de que A gane a B es
 * {@code 1 / (1 + 10^((EloB - EloA) / 400))}), ajustado por máxima verosimilitud, con el primer
 * participante en 0. Para que nadie tenga un Elo infinito por ganarlo o perderlo todo, cada pareja
 * suma un empate "de regalo". El intervalo del 95 % se calcula remuestreando los resultados
 * (bootstrap).
 * <pre>
 *   java es.uclm.go.common.ia.Torneo partidas-por-pareja tiempo-ms hilos salida.md participante...
 * </pre>
 * Participantes: {@code facil}, {@code normal}, {@code dificil}, {@code experta} o
 * {@code red:fichero.bin} (una red concreta con PUCT).
 */
public final class Torneo {

    // Constantes
    private static final int TAMANO = 9;
    private static final double KOMI = 7.5;
    private static final int MAXIMO_JUGADAS = TAMANO * TAMANO * 3;
    private static final int SIMULACIONES_MUERTAS = 1000;
    private static final int REMUESTREOS = 1000;
    private static final int ITERACIONES_AJUSTE = 2000;

    // Atributos
    private final List<String> nombres = new ArrayList<>();
    private final List<LongFunction<JugadorIA>> fabricas = new ArrayList<>();
    private int[][] victorias;   // victorias[i][j]: partidas que i ha ganado a j
    private int[][] jugadas;     // jugadas[i][j]: partidas entre i y j

    // Metodos
    public static void main(String[] args) throws Exception {
        if (args.length < 6) {
            System.err.println("Uso: Torneo partidas-por-pareja tiempo-ms hilos salida.md participante...");
            System.exit(2);
        }
        int partidas = Integer.parseInt(args[0]);
        long tiempo = Long.parseLong(args[1]);
        int hilos = Integer.parseInt(args[2]);
        Path salida = Path.of(args[3]);
        Torneo t = new Torneo();
        for (int i = 4; i < args.length; i++) {
            t.anadir(args[i]);
        }
        t.jugar(partidas, tiempo, hilos);
        String informe = t.informe(partidas, tiempo, new Random(2026));
        System.out.println(informe);
        Files.writeString(salida, informe, StandardCharsets.UTF_8);
    }

    /** Añade un participante por su nombre (ver la descripción de la clase). */
    public void anadir(String participante) {
        switch (participante) {
            case "facil" -> anadir("Fácil", s -> new IAHeuristica(new Random(s)));
            case "normal" -> anadir("Normal", s -> new IAMonteCarlo(new Random(s), Integer.MAX_VALUE, "Normal",
                    Patrones.uniformes(), 1, false));
            case "dificil" -> anadir("Difícil", s -> new IAMonteCarlo(new Random(s), Integer.MAX_VALUE, "Difícil",
                    Patrones.aprendidos(), 1, false));
            case "experta" -> anadir("Experta", s -> conRed(RedNeuronal.incluida(), "Experta", s));
            default -> {
                if (!participante.startsWith("red:")) {
                    throw new IllegalArgumentException("Participante desconocido: " + participante);
                }
                Path fichero = Path.of(participante.substring(4));
                RedNeuronal red;
                try {
                    red = RedNeuronal.leer(fichero);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                String nombre = String.valueOf(fichero.getFileName());
                anadir(nombre, s -> conRed(red, nombre, s));
            }
        }
    }

    /** Añade un participante cualquiera: un nombre y cómo crear su IA a partir de una semilla. */
    public void anadir(String nombre, LongFunction<JugadorIA> fabrica) {
        nombres.add(nombre);
        fabricas.add(fabrica);
    }

    private static JugadorIA conRed(RedNeuronal red, String nombre, long semilla) {
        return new IAPuct(red, Integer.MAX_VALUE, nombre, 1, false, new Random(semilla), new IAHeuristica());
    }

    /**
     * Juega todas las partidas: cada pareja, "partidas" veces, la mitad con cada color.
     *
     * @param tiempoMs lo que piensa cada IA en cada jugada
     * @param hilos    cuántas partidas a la vez
     */
    public void jugar(int partidas, long tiempoMs, int hilos) throws InterruptedException {
        int n = nombres.size();
        victorias = new int[n][n];
        jugadas = new int[n][n];
        List<int[]> encuentros = new ArrayList<>();   // {negras, blancas, semilla}
        int semilla = 0;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                for (int k = 0; k < partidas; k++) {
                    encuentros.add(k % 2 == 0 ? new int[] {i, j, semilla++} : new int[] {j, i, semilla++});
                }
            }
        }
        ExecutorService ejecutor = Executors.newFixedThreadPool(hilos);
        try {
            List<Future<Piedra>> resultados = new ArrayList<>();
            for (int[] e : encuentros) {
                resultados.add(ejecutor.submit(() -> partida(fabricas.get(e[0]).apply(e[2]),
                        fabricas.get(e[1]).apply(e[2] + 1_000_000L), tiempoMs, new Random(e[2]))));
            }
            for (int k = 0; k < encuentros.size(); k++) {
                int[] e = encuentros.get(k);
                Piedra ganador = resultados.get(k).get();
                int gana = ganador == Piedra.NEGRA ? e[0] : e[1];
                int pierde = ganador == Piedra.NEGRA ? e[1] : e[0];
                victorias[gana][pierde]++;
                jugadas[gana][pierde]++;
                jugadas[pierde][gana]++;
                System.out.printf("%d/%d: %s (negras) contra %s → gana %s%n", k + 1, encuentros.size(),
                        nombres.get(e[0]), nombres.get(e[1]), nombres.get(gana));
            }
        } catch (ExecutionException e) {
            throw new IllegalStateException("Ha fallado una partida", e.getCause());
        } finally {
            ejecutor.shutdownNow();
        }
    }

    /** Una partida hasta dos pases (o el máximo de jugadas). Con komi 7,5 no hay empates. */
    static Piedra partida(JugadorIA negras, JugadorIA blancas, long tiempoMs, Random azar) {
        GameState g = new GameState(TAMANO, KOMI);
        for (int i = 0; i < MAXIMO_JUGADAS && g.getPasesConsecutivos() < 2; i++) {
            Piedra turno = g.getTurno();
            Optional<Point> j = (turno == Piedra.NEGRA ? negras : blancas).decidir(g, tiempoMs);
            if (j.isPresent() && GoRules.esLegal(g, turno, j.get())) {
                GoRules.jugar(g, turno, j.get());
            } else {
                GoRules.pasar(g, turno);
            }
        }
        Set<Point> muertas = EstimadorMuertas.estimar(g, SIMULACIONES_MUERTAS, azar);
        return ScoreCalculator.calcular(g.getTablero(), muertas, KOMI).getGanador();
    }

    /**
     * Elo de cada participante por máxima verosimilitud (Bradley-Terry, algoritmo MM), el primero en 0.
     *
     * @param ganadas ganadas[i][j]: victorias de i contra j
     * @param total   total[i][j]: partidas entre i y j
     */
    static double[] ajustarElo(double[][] ganadas, double[][] total) {
        int n = ganadas.length;
        double[] fuerza = new double[n];
        Arrays.fill(fuerza, 1);
        for (int it = 0; it < ITERACIONES_AJUSTE; it++) {
            for (int i = 0; i < n; i++) {
                double w = 0;
                double d = 0;
                for (int j = 0; j < n; j++) {
                    if (j != i) {
                        w += ganadas[i][j];
                        d += total[i][j] / (fuerza[i] + fuerza[j]);
                    }
                }
                fuerza[i] = d > 0 ? w / d : fuerza[i];
            }
            double base = fuerza[0];
            for (int i = 0; i < n; i++) {
                fuerza[i] /= base;
            }
        }
        double[] elo = new double[n];
        for (int i = 0; i < n; i++) {
            elo[i] = 400 * Math.log10(fuerza[i]);
        }
        return elo;
    }

    /** Los resultados con el empate de regalo de cada pareja (medio punto para cada uno). */
    private static double[][][] conRegalo(int[][] victorias, int[][] jugadas) {
        int n = victorias.length;
        double[][] g = new double[n][n];
        double[][] t = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (i != j) {
                    g[i][j] = victorias[i][j] + 0.5;
                    t[i][j] = jugadas[i][j] + 1;
                }
            }
        }
        return new double[][][] {g, t};
    }

    /** @return el Elo de cada participante (el primero, 0) con los resultados jugados */
    public double[] elo() {
        double[][][] r = conRegalo(victorias, jugadas);
        return ajustarElo(r[0], r[1]);
    }

    /** @return [participante][0 = límite bajo, 1 = alto] del intervalo del 95 %, remuestreando */
    double[][] intervalos(Random azar) {
        int n = nombres.size();
        double[][] muestras = new double[n][REMUESTREOS];
        for (int m = 0; m < REMUESTREOS; m++) {
            int[][] v = new int[n][n];
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    int partidas = jugadas[i][j];
                    double p = partidas == 0 ? 0.5 : (double) victorias[i][j] / partidas;
                    for (int k = 0; k < partidas; k++) {
                        if (azar.nextDouble() < p) {
                            v[i][j]++;
                        } else {
                            v[j][i]++;
                        }
                    }
                }
            }
            double[][][] r = conRegalo(v, jugadas);
            double[] e = ajustarElo(r[0], r[1]);
            for (int i = 0; i < n; i++) {
                muestras[i][m] = e[i];
            }
        }
        double[][] intervalo = new double[n][2];
        for (int i = 0; i < n; i++) {
            Arrays.sort(muestras[i]);
            intervalo[i][0] = muestras[i][(int) (REMUESTREOS * 0.025)];
            intervalo[i][1] = muestras[i][(int) (REMUESTREOS * 0.975) - 1];
        }
        return intervalo;
    }

    /** El informe en Markdown: Elo con intervalos y la tabla de resultados por parejas. */
    public String informe(int partidas, long tiempoMs, Random azar) {
        int n = nombres.size();
        double[] elo = elo();
        double[][] intervalo = intervalos(azar);
        StringBuilder sb = new StringBuilder();
        sb.append("# Torneo entre niveles de la IA (").append(LocalDate.now()).append(")\n\n");
        sb.append(String.format(Locale.ROOT, "9x9, komi 7.5, %d partidas por pareja (mitad con cada color), "
                + "%d ms por jugada, un hilo por IA. Recuento por área con las muertas de EstimadorMuertas.%n%n",
                partidas, tiempoMs));
        sb.append("| Participante | Elo | Intervalo 95 % | Victorias |\n|---|---:|---:|---:|\n");
        Integer[] orden = new Integer[n];
        for (int i = 0; i < n; i++) {
            orden[i] = i;
        }
        Arrays.sort(orden, (a, b) -> Double.compare(elo[b], elo[a]));
        for (int i : orden) {
            int ganadas = 0;
            int total = 0;
            for (int j = 0; j < n; j++) {
                ganadas += victorias[i][j];
                total += jugadas[i][j];
            }
            sb.append(String.format(Locale.ROOT, "| %s | %.0f | %.0f a %.0f | %d de %d |%n", nombres.get(i), elo[i],
                    intervalo[i][0], intervalo[i][1], ganadas, total));
        }
        sb.append("\nVictorias de la fila contra la columna:\n\n|  |");
        for (String nombre : nombres) {
            sb.append(' ').append(nombre).append(" |");
        }
        sb.append("\n|---|").append("---:|".repeat(n)).append('\n');
        for (int i = 0; i < n; i++) {
            sb.append("| ").append(nombres.get(i)).append(" |");
            for (int j = 0; j < n; j++) {
                sb.append(i == j ? " — |" : " " + victorias[i][j] + "/" + jugadas[i][j] + " |");
            }
            sb.append('\n');
        }
        sb.append("\nEl Elo es relativo (el primer participante vale 0) y cada pareja suma un empate de regalo "
                + "para que nadie tenga un Elo infinito.\n");
        return sb.toString();
    }
}
