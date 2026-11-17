package es.uclm.go.common.ia;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Patrones 3x3 aprendidos: lo buena que suele ser una jugada según cómo están sus 8 casillas
 * de alrededor. Cada casilla vecina puede estar vacía, tener una piedra propia (del que juega),
 * una del rival o caer fuera del tablero; eso da un código de 16 bits (2 bits por vecina).
 * <p>
 * Un patrón girado o visto en un espejo es el mismo patrón (8 simetrías), así que todas sus
 * versiones comparten un mismo código "canónico" (el menor de los 8).
 * <p>
 * Cada patrón tiene un peso ("gamma"): cuántas veces más que una jugada normal se eligió en las
 * partidas de entrenamiento (EntrenadorPatrones). 1 es lo normal, 3 es "tres veces más de lo
 * normal" y 0,2 "cinco veces menos". Los objetos de esta clase no cambian después de crearlos,
 * así que se pueden usar desde varios hilos a la vez.
 */
public final class Patrones {

    // Constantes
    /** Dónde está el fichero de pesos dentro de los recursos. */
    public static final String RECURSO = "/ia/patrones.txt";
    /** Cuántos códigos distintos hay (4 estados en 8 vecinas = 4^8). */
    static final int CODIGOS = 1 << 16;
    /** Suavizado: cada patrón empieza como si se hubiera visto estas veces con la media de elecciones. */
    static final double VISTAS_PREVIAS = 10;

    static final int VACIA = 0;
    static final int PROPIA = 1;
    static final int RIVAL = 2;
    static final int FUERA = 3;

    /** Las 8 vecinas, en este orden: fila de arriba, los dos lados y fila de abajo. */
    private static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] DY = {-1, -1, -1, 0, 0, 1, 1, 1};

    /** CANONICO[codigo]: el código canónico de su patrón (el menor de sus 8 simetrías). */
    private static final int[] CANONICO = calcularCanonicos();

    // Atributos
    private final float[] gamma;     // por código (no solo canónico), para no buscar al usarlo
    private final int patrones;      // cuántos patrones canónicos vienen en el fichero
    private final boolean uniformes;

    // Constructores
    private Patrones(float[] gamma, int patrones, boolean uniformes) {
        this.gamma = gamma;
        this.patrones = patrones;
        this.uniformes = uniformes;
    }

    // Metodos
    /** @return patrones "sin aprender": todos pesan 1 (es como no usarlos) */
    public static Patrones uniformes() {
        float[] gamma = new float[CODIGOS];
        Arrays.fill(gamma, 1f);
        return new Patrones(gamma, 0, true);
    }

    /**
     * Los patrones del fichero de recursos {@value #RECURSO}, cargados una sola vez para todo
     * el programa. Si el fichero no está (por ejemplo, aún no se ha entrenado), son uniformes.
     */
    public static Patrones aprendidos() {
        return Cargados.PATRONES;
    }

    /**
     * Lee un fichero de patrones: líneas "código visto elegido" (las que empiezan por # son
     * comentarios). El peso de cada patrón es la proporción de veces que se eligió dividida por
     * la media de todos, así que una jugada "normal" pesa 1:
     * <pre>
     *   peso = (elegido + 10 * media) / (visto + 10) / media      con media = elegidos / vistos
     * </pre>
     * 💡 Suavizado: es como si cada patrón se hubiera visto 10 veces más con una proporción
     * normal. Así un patrón visto 2 veces y elegido 1 no pasa a valer muchísimo, y uno que no
     * se ha visto nunca pesa exactamente 1.
     *
     * @throws IOException              si no se puede leer
     * @throws IllegalArgumentException si alguna línea no tiene el formato correcto
     */
    public static Patrones leer(Reader origen) throws IOException {
        int[] vistos = new int[CODIGOS];
        int[] elegidos = new int[CODIGOS];
        long totalVistos = 0;
        long totalElegidos = 0;
        int patrones = 0;
        BufferedReader lector = new BufferedReader(origen);
        String linea;
        int numero = 0;
        while ((linea = lector.readLine()) != null) {
            numero++;
            linea = linea.strip();
            if (linea.isEmpty() || linea.startsWith("#")) {
                continue;
            }
            String[] partes = linea.split("\\s+");
            try {
                int codigo = Integer.parseInt(partes[0]);
                int visto = Integer.parseInt(partes[1]);
                int elegido = Integer.parseInt(partes[2]);
                if (partes.length != 3 || codigo < 0 || codigo >= CODIGOS || CANONICO[codigo] != codigo
                        || visto < 0 || elegido < 0 || elegido > visto) {
                    throw new IllegalArgumentException("Línea " + numero + " no válida: " + linea);
                }
                vistos[codigo] = visto;
                elegidos[codigo] = elegido;
                totalVistos += visto;
                totalElegidos += elegido;
                patrones++;
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                throw new IllegalArgumentException("Línea " + numero + " no válida: " + linea, e);
            }
        }
        if (totalElegidos == 0) {
            return uniformes();
        }
        double media = (double) totalElegidos / totalVistos;
        float[] gamma = new float[CODIGOS];
        for (int codigo = 0; codigo < CODIGOS; codigo++) {
            int canonico = CANONICO[codigo];
            double proporcion = (elegidos[canonico] + VISTAS_PREVIAS * media) / (vistos[canonico] + VISTAS_PREVIAS);
            gamma[codigo] = (float) (proporcion / media);
        }
        return new Patrones(gamma, patrones, false);
    }

    /**
     * El código del patrón alrededor de una casilla, visto por el color que jugaría en ella.
     *
     * @param t     el tablero
     * @param c     la casilla (normalmente vacía)
     * @param quien NEGRA o BLANCA: quién jugaría
     */
    public static int codigo(TableroRapido t, int c, int quien) {
        int n = t.getTamano();
        int x = c % n;
        int y = c / n;
        int codigo = 0;
        for (int k = 0; k < 8; k++) {
            int vx = x + DX[k];
            int vy = y + DY[k];
            int estado;
            if (vx < 0 || vy < 0 || vx >= n || vy >= n) {
                estado = FUERA;
            } else {
                int color = t.get(vy * n + vx);
                estado = color == TableroRapido.VACIA ? VACIA : color == quien ? PROPIA : RIVAL;
            }
            codigo |= estado << (2 * k);
        }
        return codigo;
    }

    /** @return el código canónico (el mismo para las 8 versiones giradas o reflejadas) */
    public static int canonico(int codigo) {
        return CANONICO[codigo];
    }

    /** @return el peso del patrón alrededor de la casilla para quien jugaría en ella (1 = normal) */
    public double peso(TableroRapido t, int c, int quien) {
        return gamma[codigo(t, c, quien)];
    }

    /** @return el peso de un código (1 = normal) */
    public double peso(int codigo) {
        return gamma[codigo];
    }

    /** Calcula, para cada código, el menor de los códigos de sus 8 simetrías. */
    private static int[] calcularCanonicos() {
        // Para cada simetría, a qué posición va a parar cada una de las 8 vecinas
        int[][] destino = new int[8][8];
        for (int s = 0; s < 8; s++) {
            for (int k = 0; k < 8; k++) {
                int x = DX[k];
                int y = DY[k];
                // s = 0..3: girar s cuartos de vuelta; s = 4..7: lo mismo tras reflejar en x
                if (s >= 4) {
                    x = -x;
                }
                for (int giro = 0; giro < s % 4; giro++) {
                    int viejo = x;
                    x = -y;
                    y = viejo;
                }
                destino[s][k] = posicion(x, y);
            }
        }
        int[] canonico = new int[CODIGOS];
        for (int codigo = 0; codigo < CODIGOS; codigo++) {
            int menor = codigo;
            for (int s = 1; s < 8; s++) {
                int transformado = 0;
                for (int k = 0; k < 8; k++) {
                    int estado = (codigo >> (2 * k)) & 3;
                    transformado |= estado << (2 * destino[s][k]);
                }
                menor = Math.min(menor, transformado);
            }
            canonico[codigo] = menor;
        }
        return canonico;
    }

    private static int posicion(int x, int y) {
        for (int k = 0; k < 8; k++) {
            if (DX[k] == x && DY[k] == y) {
                return k;
            }
        }
        throw new IllegalStateException("No es una vecina: " + x + "," + y);
    }

    // Getters
    /** @return cuántos patrones vienen en el fichero (0 si son uniformes) */
    public int getPatrones() {
        return patrones;
    }

    /** @return true si todos pesan 1 (no se cargó ningún fichero) */
    public boolean isUniformes() {
        return uniformes;
    }

    // Clases auxiliares
    /**
     * Carga el fichero la primera vez que se pide. 💡 La máquina virtual inicializa una clase
     * una sola vez y de forma segura entre hilos, así que no hace falta synchronized.
     */
    private static final class Cargados {

        // Constantes
        private static final Patrones PATRONES = cargar();

        // Metodos
        private static Patrones cargar() {
            try (InputStream entrada = Patrones.class.getResourceAsStream(RECURSO)) {
                if (entrada == null) {
                    return uniformes();
                }
                return leer(new InputStreamReader(entrada, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo leer " + RECURSO, e);
            }
        }
    }
}
