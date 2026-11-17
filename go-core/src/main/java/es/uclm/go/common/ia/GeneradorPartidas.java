package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;

/**
 * Genera los datos con los que aprende la red neuronal: una IA juega contra sí misma en 9x9 y, de
 * cada posición, se apunta lo que veía (EntradaRed), cuántas veces visitó cada jugada su búsqueda
 * y cómo acabó la partida.
 * <p>
 * Las partidas se guardan por lotes, un fichero por lote ({@code lote-00001.bin}), y cada lote
 * usa su número como semilla: si se corta, al volver a lanzarlo salta los lotes que ya existen
 * (reanudable) y lo que sale es siempre lo mismo. Cada hilo juega un lote entero con una IA de
 * un solo hilo.
 * <p>
 * Para que no se repitan siempre las mismas partidas, las primeras jugadas no son la más visitada,
 * sino una al azar con probabilidad proporcional a sus visitas.
 * <p>
 * Formato del fichero (todo big-endian, como DataOutputStream; lo lee ia-entrenamiento/datos.py):
 * <pre>
 *   cabecera:  "GODATOS1" (8 bytes ASCII), int planos, int tamaño
 *   cada posición (n = tamaño * tamaño):
 *     planos * n bits, plano a plano, empaquetados de 8 en 8 (el primero en el bit más alto)
 *     (n + 1) unsigned short: visitas de cada casilla y, la última, de pasar
 *     byte: resultado para el que juega (1 gana, -1 pierde, 0 empate)
 *     n bytes: dueño final de cada casilla para el que juega (1 suya, -1 del rival, 0 de nadie)
 * </pre>
 * Se lanza desde la carpeta raíz del proyecto:
 * <pre>
 *   java es.uclm.go.common.ia.GeneradorPartidas carpeta lotes [partidas-por-lote] [simulaciones] [hilos] [red]
 * </pre>
 * Sin red juega el nivel Difícil (IAMonteCarlo con patrones) con ese número de simulaciones; con
 * el fichero de una red, IAPuct con ese número de visitas.
 */
public final class GeneradorPartidas {

    // Constantes
    /** Lo que se escribe al principio de cada fichero, para reconocerlo. */
    public static final String MAGICO = "GODATOS1";
    private static final int TAMANO = 9;
    private static final double KOMI = 7.5;
    /** Las primeras jugadas de cada partida se eligen al azar según las visitas. */
    private static final int JUGADAS_AL_AZAR = 12;
    private static final long SIN_LIMITE_MS = 3_600_000;

    // Atributos
    private final LongFunction<IAConVisitas> fabrica;
    private final int partidasPorLote;

    // Constructores
    /**
     * @param fabrica         crea una IA nueva a partir de una semilla (una por lote)
     * @param partidasPorLote cuántas partidas tiene cada lote
     */
    public GeneradorPartidas(LongFunction<IAConVisitas> fabrica, int partidasPorLote) {
        this.fabrica = fabrica;
        this.partidasPorLote = partidasPorLote;
    }

    // Metodos
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Uso: GeneradorPartidas carpeta lotes [partidas-por-lote] [simulaciones] [hilos] [red]");
            System.exit(2);
        }
        Path carpeta = Path.of(args[0]);
        int lotes = Integer.parseInt(args[1]);
        int porLote = args.length > 2 ? Integer.parseInt(args[2]) : 20;
        int simulaciones = args.length > 3 ? Integer.parseInt(args[3]) : 2500;
        int hilos = args.length > 4 ? Integer.parseInt(args[4])
                : Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        LongFunction<IAConVisitas> fabrica;
        if (args.length > 5) {
            RedNeuronal red = RedNeuronal.leer(Path.of(args[5]));
            fabrica = semilla -> IAPuct.paraEntrenar(red, simulaciones, new Random(semilla));
        } else {
            fabrica = semilla -> new IAMonteCarlo(new Random(semilla), simulaciones, "Generador",
                    Patrones.aprendidos());
        }
        new GeneradorPartidas(fabrica, porLote).generar(carpeta, lotes, hilos);
    }

    /**
     * Genera los lotes que falten, del 1 al indicado, con varios hilos.
     *
     * @return cuántos lotes se han generado ahora (los que ya existían no cuentan)
     */
    public int generar(Path carpeta, int lotes, int hilos) throws IOException, InterruptedException {
        Files.createDirectories(carpeta);
        List<Integer> pendientes = new ArrayList<>();
        for (int i = 1; i <= lotes; i++) {
            if (!Files.exists(fichero(carpeta, i))) {
                pendientes.add(i);
            }
        }
        System.out.printf("%d lotes de %d partidas; faltan %d%n", lotes, partidasPorLote, pendientes.size());
        long inicio = System.nanoTime();
        AtomicInteger hechos = new AtomicInteger();
        ExecutorService ejecutor = Executors.newFixedThreadPool(hilos);
        try {
            List<Future<?>> tareas = new ArrayList<>();
            for (int lote : pendientes) {
                tareas.add(ejecutor.submit(() -> {
                    int posiciones = generarLote(carpeta, lote);
                    int n = hechos.incrementAndGet();
                    System.out.printf("Lote %d hecho (%d posiciones). %d de %d, %d s%n", lote, posiciones,
                            n, pendientes.size(), (System.nanoTime() - inicio) / 1_000_000_000L);
                    return null;
                }));
            }
            for (Future<?> f : tareas) {
                f.get();
            }
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException("Ha fallado un lote", e.getCause());
        } finally {
            ejecutor.shutdownNow();
        }
        return pendientes.size();
    }

    /**
     * Juega un lote y lo guarda (primero en un temporal, que luego se renombra: un lote a medias
     * nunca parece hecho).
     *
     * @return cuántas posiciones tiene
     */
    int generarLote(Path carpeta, int lote) throws IOException {
        IAConVisitas ia = fabrica.apply(lote);
        Random azar = new Random(-lote);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int posiciones = 0;
        try (DataOutputStream salida = new DataOutputStream(bytes)) {
            escribirCabecera(salida);
            for (int i = 0; i < partidasPorLote; i++) {
                posiciones += jugarPartida(ia, azar, salida);
            }
        }
        Path destino = fichero(carpeta, lote);
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temporal))) {
            bytes.writeTo(out);
        }
        Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return posiciones;
    }

    /** Escribe "GODATOS1", los planos y el tamaño. */
    static void escribirCabecera(DataOutputStream salida) throws IOException {
        salida.write(MAGICO.getBytes(StandardCharsets.US_ASCII));
        salida.writeInt(EntradaRed.PLANOS);
        salida.writeInt(TAMANO);
    }

    /**
     * Juega una partida entera de la IA contra sí misma y escribe todas sus posiciones.
     *
     * @return cuántas posiciones ha escrito
     */
    int jugarPartida(IAConVisitas ia, Random azar, DataOutputStream salida) throws IOException {
        GameState g = new GameState(TAMANO, KOMI);
        int n = TAMANO * TAMANO;
        List<float[]> entradas = new ArrayList<>();
        List<int[]> visitas = new ArrayList<>();
        List<Integer> turnos = new ArrayList<>();
        int maximo = n * 3;
        for (int jugada = 0; jugada < maximo && g.getPasesConsecutivos() < 2; jugada++) {
            float[] entrada = EntradaRed.desde(g);
            Optional<Point> decidida = ia.decidir(g, SIN_LIMITE_MS);
            int[] v = ia.getVisitasRaiz();
            if (decidida.isEmpty()) {
                v = new int[n + 1];   // ha decidido pasar (aunque la búsqueda prefiriera otra): se aprende eso
                v[n] = 1;
            }
            Optional<Point> elegida = jugada < JUGADAS_AL_AZAR && decidida.isPresent()
                    ? Optional.of(alAzar(g, v, azar).orElse(decidida.get())) : decidida;
            entradas.add(entrada);
            visitas.add(v);
            turnos.add(TableroRapido.codigo(g.getTurno()));
            if (elegida.isEmpty()) {
                GoRules.pasar(g, g.getTurno());
            } else {
                GoRules.jugar(g, g.getTurno(), elegida.get());
            }
        }
        TableroRapido fin = TableroRapido.desde(g);
        double resultado = fin.resultado();
        int ganador = resultado > 0 ? TableroRapido.NEGRA : resultado < 0 ? TableroRapido.BLANCA : TableroRapido.VACIA;
        int[] dueno = new int[n];
        fin.propietarios(dueno);
        for (int i = 0; i < entradas.size(); i++) {
            escribirPosicion(salida, entradas.get(i), visitas.get(i), turnos.get(i), ganador, dueno);
        }
        return entradas.size();
    }

    /** Una jugada legal al azar, con probabilidad proporcional a sus visitas (sin contar pasar). */
    private static Optional<Point> alAzar(GameState g, int[] visitas, Random azar) {
        TableroRapido t = TableroRapido.desde(g);
        long total = 0;
        for (int c = 0; c < visitas.length - 1; c++) {
            total += visitas[c];
        }
        if (total == 0) {
            return Optional.empty();
        }
        long tirada = (long) (azar.nextDouble() * total);
        for (int c = 0; c < visitas.length - 1; c++) {
            tirada -= visitas[c];
            if (tirada < 0) {
                Point p = t.punto(c);
                return GoRules.esLegal(g, g.getTurno(), p) ? Optional.of(p) : Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** Escribe una posición en el formato del fichero (ver la descripción de la clase). */
    static void escribirPosicion(DataOutputStream salida, float[] entrada, int[] visitas, int turno, int ganador,
                                 int[] dueno) throws IOException {
        int bits = 0;
        int cuenta = 0;
        for (float valor : entrada) {
            bits = (bits << 1) | (valor > 0.5f ? 1 : 0);
            if (++cuenta == 8) {
                salida.writeByte(bits);
                bits = 0;
                cuenta = 0;
            }
        }
        if (cuenta > 0) {
            salida.writeByte(bits << (8 - cuenta));
        }
        for (int v : visitas) {
            salida.writeShort(Math.min(v, 0xFFFF));
        }
        salida.writeByte(ganador == TableroRapido.VACIA ? 0 : ganador == turno ? 1 : -1);
        for (int d : dueno) {
            salida.writeByte(d == TableroRapido.VACIA ? 0 : d == turno ? 1 : -1);
        }
    }

    /** @return el fichero de un lote: lote-00001.bin */
    static Path fichero(Path carpeta, int lote) {
        return carpeta.resolve(String.format("lote-%05d.bin", lote));
    }
}
