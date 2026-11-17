package es.uclm.go.common.ia;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Red neuronal residual (como la de AlphaGo Zero, pero pequeña) que, dada una posición
 * (EntradaRed), dice dos cosas:
 * <ul>
 *   <li><b>política</b>: la probabilidad de cada jugada de ser la buena (una por casilla, más pasar);</li>
 *   <li><b>valor</b>: de -1 (pierde seguro) a 1 (gana seguro), para el que juega.</li>
 * </ul>
 * Aquí solo se <b>calcula</b> (en Java puro, sin librerías): se entrena en Python con PyTorch
 * (carpeta ia-entrenamiento) y se exporta a un fichero propio que lee este método leer().
 * <p>
 * Estructura (las normalizaciones de lotes ya vienen sumadas a las convoluciones al exportar):
 * <pre>
 *   entrada (PLANOS) → conv 3x3 → ReLU
 *   bloques × [conv 3x3 → ReLU → conv 3x3 → + atajo → ReLU]
 *   política: conv 1x1 (2 canales) → ReLU → lineal → casillas + 1
 *   valor:    conv 1x1 (1 canal)   → ReLU → lineal (64) → ReLU → lineal (1) → tanh
 * </pre>
 * Las activaciones se guardan casilla a casilla ([casilla][canal]): así el bucle de dentro de la
 * convolución recorre los canales de salida seguidos y la JVM lo vectoriza.
 * <p>
 * Formato del fichero (big-endian; lo escribe ia-entrenamiento/exportar.py):
 * <pre>
 *   "GORED001", int planos, int tamaño, int bloques, int canales, int ocultas (del valor)
 *   floats: conv de entrada [9][planos][canales] y sesgo [canales];
 *           cada bloque, dos convs [9][canales][canales] + sesgo [canales];
 *           política: conv 1x1 [canales][2] + sesgo [2], lineal [casillas+1][2*casillas] + sesgo;
 *           valor: conv 1x1 [canales][1] + sesgo [1], lineal [ocultas][casillas] + sesgo,
 *                  lineal [1][ocultas] + sesgo [1]
 * </pre>
 * Las lineales esperan su entrada canal a canal (canal * casillas + casilla), como PyTorch.
 * Es inmutable: varios hilos pueden usar la misma red a la vez.
 */
public final class RedNeuronal {

    // Constantes
    /** Lo que se escribe al principio de cada fichero, para reconocerlo. */
    public static final String MAGICO = "GORED001";
    /** El recurso con la red que usa el nivel Experta. */
    public static final String RECURSO = "/ia/red9.bin";
    private static final int CANALES_POLITICA = 2;
    private static final int MAXIMO_TAMANO = 25;
    private static final int MAXIMO_CANALES = 1024;

    // Atributos
    private final int planos;
    private final int tamano;
    private final int casillas;
    private final int bloques;
    private final int canales;
    private final int ocultas;
    private final int[][] alrededor;   // alrededor[c][k]: casilla en la posición k del 3x3 de c, o -1
    private final float[][] entradaPesos;    // una fila de "canales" pesos por cada (k, canal de entrada)
    private final float[] entradaSesgo;
    private final float[][][] bloquePesos;   // 2 por bloque
    private final float[][] bloqueSesgos;
    private final float[] politicaConv;
    private final float[] politicaConvSesgo;
    private final float[] politicaLineal;
    private final float[] politicaLinealSesgo;
    private final float[] valorConv;
    private final float[] valorConvSesgo;
    private final float[] valorOculta;
    private final float[] valorOcultaSesgo;
    private final float[] valorSalida;
    private final float[] valorSalidaSesgo;

    // Constructores
    private RedNeuronal(DataInputStream in) throws IOException {
        byte[] magico = new byte[MAGICO.length()];
        in.readFully(magico);
        if (!MAGICO.equals(new String(magico, StandardCharsets.US_ASCII))) {
            throw new IOException("No es un fichero de red neuronal (falta " + MAGICO + ")");
        }
        this.planos = in.readInt();
        this.tamano = in.readInt();
        this.bloques = in.readInt();
        this.canales = in.readInt();
        this.ocultas = in.readInt();
        if (planos != EntradaRed.PLANOS || tamano < 2 || tamano > MAXIMO_TAMANO || bloques < 0
                || canales < 1 || canales > MAXIMO_CANALES || ocultas < 1 || ocultas > MAXIMO_CANALES) {
            throw new IOException("Cabecera de red no válida: planos " + planos + ", tamaño " + tamano
                    + ", bloques " + bloques + ", canales " + canales + ", ocultas " + ocultas);
        }
        this.casillas = tamano * tamano;
        this.alrededor = calcularAlrededor(tamano);
        this.entradaPesos = leerFilas(in, 9 * planos, canales);
        this.entradaSesgo = leer(in, canales);
        this.bloquePesos = new float[2 * bloques][][];
        this.bloqueSesgos = new float[2 * bloques][];
        for (int i = 0; i < 2 * bloques; i++) {
            bloquePesos[i] = leerFilas(in, 9 * canales, canales);
            bloqueSesgos[i] = leer(in, canales);
        }
        this.politicaConv = leer(in, canales * CANALES_POLITICA);
        this.politicaConvSesgo = leer(in, CANALES_POLITICA);
        this.politicaLineal = leer(in, (casillas + 1) * CANALES_POLITICA * casillas);
        this.politicaLinealSesgo = leer(in, casillas + 1);
        this.valorConv = leer(in, canales);
        this.valorConvSesgo = leer(in, 1);
        this.valorOculta = leer(in, ocultas * casillas);
        this.valorOcultaSesgo = leer(in, ocultas);
        this.valorSalida = leer(in, ocultas);
        this.valorSalidaSesgo = leer(in, 1);
        if (in.read() != -1) {
            throw new IOException("El fichero de la red tiene datos de más");
        }
    }

    // Metodos
    /**
     * Lee una red del formato propio (ver la descripción de la clase).
     *
     * @throws IOException si no se puede leer o no tiene el formato
     */
    public static RedNeuronal leer(InputStream origen) throws IOException {
        return new RedNeuronal(new DataInputStream(new BufferedInputStream(origen)));
    }

    /** Lee una red de un fichero. */
    public static RedNeuronal leer(Path fichero) throws IOException {
        try (InputStream in = Files.newInputStream(fichero)) {
            return leer(in);
        }
    }

    /**
     * La red del nivel Experta, que va dentro del programa. Se lee una sola vez, la primera que se pide.
     *
     * @throws UncheckedIOException si no está o está estropeada (no debería pasar: va en el JAR)
     */
    public static RedNeuronal incluida() {
        return Incluida.RED;
    }

    private static float[] leer(DataInputStream in, int cuantos) throws IOException {
        float[] datos = new float[cuantos];
        for (int i = 0; i < cuantos; i++) {
            datos[i] = in.readFloat();
        }
        return datos;
    }

    /** Lee filas × columnas floats como un array de filas (ver convolucion: así la JVM vectoriza). */
    private static float[][] leerFilas(DataInputStream in, int filas, int columnas) throws IOException {
        float[][] datos = new float[filas][];
        for (int f = 0; f < filas; f++) {
            datos[f] = leer(in, columnas);
        }
        return datos;
    }

    /** Para cada casilla, las 9 de su 3x3 (de arriba a la izquierda a abajo a la derecha), o -1 si caen fuera. */
    private static int[][] calcularAlrededor(int tamano) {
        int[][] tabla = new int[tamano * tamano][9];
        for (int y = 0; y < tamano; y++) {
            for (int x = 0; x < tamano; x++) {
                for (int k = 0; k < 9; k++) {
                    int nx = x + k % 3 - 1;
                    int ny = y + k / 3 - 1;
                    boolean dentro = nx >= 0 && ny >= 0 && nx < tamano && ny < tamano;
                    tabla[y * tamano + x][k] = dentro ? ny * tamano + nx : -1;
                }
            }
        }
        return tabla;
    }

    /**
     * Evalúa una posición.
     *
     * @param entrada los planos de EntradaRed (PLANOS * casillas, plano a plano)
     * @return la política (sin normalizar: logits, casillas + 1) y el valor
     */
    public Evaluacion evaluar(float[] entrada) {
        if (entrada.length != planos * casillas) {
            throw new IllegalArgumentException("La entrada debe tener " + planos * casillas + " valores");
        }
        // De plano a plano a casilla a casilla
        float[] x = new float[casillas * planos];
        for (int p = 0; p < planos; p++) {
            for (int c = 0; c < casillas; c++) {
                x[c * planos + p] = entrada[p * casillas + c];
            }
        }
        float[] a = new float[casillas * canales];
        convolucion(x, planos, entradaPesos, entradaSesgo, a);
        relu(a);
        float[] b = new float[casillas * canales];
        float[] s = new float[casillas * canales];
        for (int i = 0; i < bloques; i++) {
            convolucion(a, canales, bloquePesos[2 * i], bloqueSesgos[2 * i], b);
            relu(b);
            convolucion(b, canales, bloquePesos[2 * i + 1], bloqueSesgos[2 * i + 1], s);
            for (int j = 0; j < s.length; j++) {
                a[j] = Math.max(0f, s[j] + a[j]);
            }
        }
        return new Evaluacion(politica(a), valor(a));
    }

    /**
     * Convolución 3x3 con relleno de ceros: salida[c][co] = sesgo[co] + suma de pesos * entrada.
     * <p>
     * El bucle de dentro suma una fila de pesos entera a un acumulador, los dos empezando en 0:
     * así la JVM lo convierte en instrucciones vectoriales (AVX). Con índices desplazados
     * ({@code salida[base + co] += v * pesos[w + co]}) no lo hace, porque no puede descartar que
     * se pisen, y va casi el doble de lento (medido).
     */
    private void convolucion(float[] entrada, int canalesEntrada, float[][] pesos, float[] sesgo, float[] salida) {
        float[] acumulador = new float[canales];
        for (int c = 0; c < casillas; c++) {
            System.arraycopy(sesgo, 0, acumulador, 0, canales);
            for (int k = 0; k < 9; k++) {
                int q = alrededor[c][k];
                if (q < 0) {
                    continue;
                }
                int origen = q * canalesEntrada;
                for (int ci = 0; ci < canalesEntrada; ci++) {
                    float v = entrada[origen + ci];
                    if (v == 0f) {
                        continue;   // tras ReLU hay muchos ceros: se ahorra la fila entera
                    }
                    float[] fila = pesos[k * canalesEntrada + ci];
                    for (int co = 0; co < fila.length; co++) {
                        acumulador[co] += v * fila[co];
                    }
                }
            }
            System.arraycopy(acumulador, 0, salida, c * canales, canales);
        }
    }

    private static void relu(float[] datos) {
        for (int i = 0; i < datos.length; i++) {
            if (datos[i] < 0f) {
                datos[i] = 0f;
            }
        }
    }

    /** Conv 1x1 de canales a "salidas" canales, con ReLU, en el orden de PyTorch (canal * casillas + casilla). */
    private float[] convolucion1x1(float[] a, float[] pesos, float[] sesgo, int salidas) {
        float[] r = new float[salidas * casillas];
        for (int c = 0; c < casillas; c++) {
            for (int o = 0; o < salidas; o++) {
                float suma = sesgo[o];
                for (int ci = 0; ci < canales; ci++) {
                    suma += a[c * canales + ci] * pesos[ci * salidas + o];
                }
                r[o * casillas + c] = Math.max(0f, suma);
            }
        }
        return r;
    }

    private static float[] lineal(float[] entrada, float[] pesos, float[] sesgo) {
        int salidas = sesgo.length;
        float[] r = new float[salidas];
        for (int o = 0; o < salidas; o++) {
            float suma = sesgo[o];
            int fila = o * entrada.length;
            for (int i = 0; i < entrada.length; i++) {
                suma += pesos[fila + i] * entrada[i];
            }
            r[o] = suma;
        }
        return r;
    }

    private float[] politica(float[] a) {
        return lineal(convolucion1x1(a, politicaConv, politicaConvSesgo, CANALES_POLITICA),
                politicaLineal, politicaLinealSesgo);
    }

    private float valor(float[] a) {
        float[] oculta = lineal(convolucion1x1(a, valorConv, valorConvSesgo, 1), valorOculta, valorOcultaSesgo);
        relu(oculta);
        return (float) Math.tanh(lineal(oculta, valorSalida, valorSalidaSesgo)[0]);
    }

    // Getters
    /** @return el tamaño de tablero para el que se entrenó (9) */
    public int getTamano() {
        return tamano;
    }

    public int getBloques() {
        return bloques;
    }

    public int getCanales() {
        return canales;
    }

    // Clases auxiliares
    /**
     * Lo que dice la red de una posición.
     *
     * @param politica logits de cada jugada (una por casilla y la última para pasar): cuanto más altos, mejor
     * @param valor    de -1 a 1, para el que juega
     */
    public record Evaluacion(float[] politica, float valor) {
    }

    /** Carga perezosa de la red incluida (la JVM garantiza que se hace una sola vez y sin carreras). */
    private static final class Incluida {
        private static final RedNeuronal RED = cargar();

        private static RedNeuronal cargar() {
            try (InputStream in = RedNeuronal.class.getResourceAsStream(RECURSO)) {
                if (in == null) {
                    throw new IOException("No está el recurso " + RECURSO);
                }
                return leer(in);
            } catch (IOException e) {
                throw new UncheckedIOException("No se ha podido cargar la red del nivel Experta", e);
            }
        }
    }
}
