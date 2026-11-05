package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * IA de los niveles Normal y Difícil: búsqueda en árbol Monte Carlo (MCTS) con UCT y RAVE.
 * <p>
 * Repite, mientras le quede tiempo, cuatro pasos:
 * <ol>
 *   <li><b>Selección</b>: baja por el árbol eligiendo en cada nodo la jugada con mejor valor UCT
 *       (lo bien que ha ido más un premio a lo poco explorado).</li>
 *   <li><b>Expansión</b>: al llegar a un nodo ya visitado, crea sus hijos (sus jugadas posibles).</li>
 *   <li><b>Simulación</b>: desde ahí juega una partida rápida hasta el final (Simulador).</li>
 *   <li><b>Retropropagación</b>: sube por el camino sumando la visita y, si ganó, la victoria.</li>
 * </ol>
 * RAVE ("todas las jugadas como si fueran la primera") aprovecha cada simulación también para
 * las jugadas que se hicieron más tarde, así los valores son útiles desde muy pocas visitas.
 * Al acabar, juega la jugada más visitada.
 * <p>
 * El nivel Difícil usa además patrones 3x3 aprendidos (Patrones) para dar a cada jugada nueva
 * del árbol un valor de partida. Las simulaciones no los usan: las hacían un 40 % más lentas y,
 * a igualdad de tiempo, ganaban menos (17 de 30) que usándolos solo en el árbol (21 de 30).
 */
public final class IAMonteCarlo implements JugadorIA {

    // Constantes
    /** Lo que significa "pasar" como jugada de un nodo. */
    private static final int PASE = -2;
    /** Cuántas visitas hacen falta para que el valor real pese más que el de RAVE. */
    private static final double EQUIVALENCIA_RAVE = 600;
    /** Peso del premio a lo poco explorado en UCT. */
    private static final double EXPLORACION = 0.25;
    /** Peso de los conocimientos previos: cuántas simulaciones RAVE "regaladas" al crear un hijo. */
    private static final int PESO_PREVIO = 50;
    /** Con la partida decidida, pasar se elige si su valor no es más de esto peor que el de la mejor jugada. */
    private static final double MARGEN_PASAR = 0.03;

    // Atributos
    private final Random azar;
    private final int maximoSimulaciones;
    private final String nombre;
    private final Patrones patrones;
    private int simulaciones;            // de la última decisión
    private double probabilidad = 0.5;   // de ganar con la jugada elegida, según la última búsqueda

    // Constructores
    /** Nivel Normal: piensa el tiempo que se le dé. */
    public IAMonteCarlo() {
        this(new Random(), Integer.MAX_VALUE, "Normal");
    }

    /**
     * Sin patrones aprendidos.
     *
     * @param azar               el generador de números aleatorios (con semilla fija se repite)
     * @param maximoSimulaciones además del tiempo, como mucho cuántas simulaciones por jugada
     * @param nombre             el nombre que se muestra
     */
    public IAMonteCarlo(Random azar, int maximoSimulaciones, String nombre) {
        this(azar, maximoSimulaciones, nombre, Patrones.uniformes());
    }

    /**
     * @param azar               el generador de números aleatorios (con semilla fija se repite)
     * @param maximoSimulaciones además del tiempo, como mucho cuántas simulaciones por jugada
     * @param nombre             el nombre que se muestra
     * @param patrones           los patrones 3x3 que usa (uniformes = como no usarlos)
     */
    public IAMonteCarlo(Random azar, int maximoSimulaciones, String nombre, Patrones patrones) {
        this.azar = azar;
        this.maximoSimulaciones = maximoSimulaciones;
        this.nombre = nombre;
        this.patrones = patrones;
    }

    // Metodos
    /** @return una IA del nivel Difícil: con los patrones aprendidos y sin máximo de simulaciones */
    public static IAMonteCarlo dificil() {
        return new IAMonteCarlo(new Random(), Integer.MAX_VALUE, "Difícil", Patrones.aprendidos());
    }

    /**
     * Piensa hasta que se acaba el tiempo, llega al máximo de simulaciones o se interrumpe el
     * hilo (por ejemplo, porque la partida ha terminado): entonces juega lo mejor que tenga.
     */
    @Override
    public Optional<Point> decidir(GameState estado, long tiempoMs) {
        long limite = System.nanoTime() + tiempoMs * 1_000_000;
        TableroRapido inicio = TableroRapido.desde(estado);
        Nodo raiz = new Nodo(PASE, inicio.getTurno());
        raiz.expandir(inicio, patrones);
        Simulador simulador = new Simulador(azar, inicio.getCasillas());
        Simulador.Registro registro = new Simulador.Registro(inicio.getCasillas() * 3 + 400);
        int[] primero = new int[inicio.getCasillas()];
        List<Nodo> camino = new ArrayList<>();

        simulaciones = 0;
        while (simulaciones < maximoSimulaciones && System.nanoTime() < limite
                && !Thread.currentThread().isInterrupted()) {
            unaSimulacion(inicio, raiz, simulador, registro, primero, camino);
            simulaciones++;
        }
        return elegirJugada(estado, inicio, raiz);
    }

    /** Selección, expansión, simulación y retropropagación una vez. */
    private void unaSimulacion(TableroRapido inicio, Nodo raiz, Simulador simulador,
                               Simulador.Registro registro, int[] primero, List<Nodo> camino) {
        TableroRapido t = inicio.copiar();
        registro.vaciar();
        camino.clear();
        camino.add(raiz);
        Nodo nodo = raiz;
        boolean terminada = false;
        // Selección: se baja mientras el nodo ya tenga hijos
        while (nodo.tieneHijos() && !terminada) {
            Nodo hijo = nodo.mejorHijoUCT();
            aplicar(t, hijo.getJugada());
            registro.anadir(hijo.getJugada(), nodo.getTurno());
            camino.add(hijo);
            nodo = hijo;
            terminada = t.getPasesConsecutivos() >= 2;
        }
        int ganador;
        if (terminada) {
            ganador = Simulador.ganador(t);   // dos pases seguidos en el árbol: la partida acaba aquí
        } else {
            // Expansión: un nodo que ya se ha visitado una vez crea sus hijos y se baja a uno
            if (nodo.getVisitas() > 0 && nodo.expandir(t, patrones)) {
                Nodo hijo = nodo.mejorHijoUCT();
                aplicar(t, hijo.getJugada());
                registro.anadir(hijo.getJugada(), nodo.getTurno());
                camino.add(hijo);
            }
            ganador = simulador.simular(t, registro, null);
        }
        retropropagar(camino, registro, primero, ganador);
    }

    private static void aplicar(TableroRapido t, int jugada) {
        if (jugada == PASE) {
            t.pasar();
        } else {
            t.jugar(jugada);
        }
    }

    /**
     * Sube por el camino. Cada nodo suma la visita y la victoria si ganó el color que jugó para
     * llegar a él. Para RAVE, cada hijo de un nodo del camino cuya jugada hizo después ese mismo
     * color (en el árbol o en la simulación) suma también una visita "como si fuera la primera".
     */
    private static void retropropagar(List<Nodo> camino, Simulador.Registro registro, int[] primero, int ganador) {
        Arrays.fill(primero, TableroRapido.VACIA);
        int k = registro.getTamano() - 1;
        for (int d = camino.size() - 1; d >= 0; d--) {
            // primero[c] = quién jugó primero en c desde este nodo (jugadas d, d+1, ... del registro)
            while (k >= d) {
                int c = registro.getCasilla(k);
                if (c >= 0) {
                    primero[c] = registro.getColor(k);
                }
                k--;
            }
            Nodo nodo = camino.get(d);
            nodo.sumar(ganador);
            nodo.sumarRave(primero, ganador);
        }
    }

    /**
     * La jugada más visitada (comprobada con GoRules, por el superko). Pasa si:
     * <ul>
     *   <li>el rival acaba de pasar y pasar gana (el árbol ha evaluado ese final exacto);</li>
     *   <li>la partida está decidida (todos los huecos vacíos tienen dueño) y pasar es casi tan
     *       bueno como lo mejor: así no se alarga la partida rellenando zonas propias;</li>
     *   <li>el rival acaba de pasar y no queda ninguna posibilidad de ganar.</li>
     * </ul>
     */
    private Optional<Point> elegirJugada(GameState estado, TableroRapido inicio, Nodo raiz) {
        List<Nodo> hijos = new ArrayList<>(raiz.getHijos());
        hijos.sort(Comparator.comparingInt(Nodo::getVisitas).reversed());
        Nodo pase = null;
        for (Nodo h : hijos) {
            if (h.getJugada() == PASE) {
                pase = h;
            }
        }
        boolean rivalHaPasado = estado.getPasesConsecutivos() == 1;
        if (pase != null && rivalHaPasado && pase.getVisitas() > 0 && pase.getValor() >= 0.5) {
            probabilidad = pase.getValor();
            return Optional.empty();
        }
        boolean decidida = estaDecidida(inicio);
        for (Nodo mejor : hijos) {
            if (mejor.getJugada() == PASE) {
                if (!decidida && !rivalHaPasado) {
                    continue;   // pasar con la partida a medias no tiene sentido aunque lo parezca
                }
                probabilidad = mejor.getValor();
                return Optional.empty();
            }
            boolean paseCasiIgual = decidida && pase != null && pase.getVisitas() > 0
                    && pase.getValor() >= mejor.getValor() - MARGEN_PASAR;
            boolean sinRemedio = rivalHaPasado && mejor.getValor() < 0.05;
            if (paseCasiIgual || sinRemedio) {
                probabilidad = pase != null ? pase.getValor() : mejor.getValor();
                return Optional.empty();
            }
            Point p = inicio.punto(mejor.getJugada());
            if (GoRules.esLegal(estado, estado.getTurno(), p)) {
                probabilidad = mejor.getValor();
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /** @return true si todos los huecos vacíos tocan piedras de un solo color (ya no hay fronteras abiertas) */
    private static boolean estaDecidida(TableroRapido t) {
        int[] dueno = new int[t.getCasillas()];
        t.propietarios(dueno);
        for (int c = 0; c < dueno.length; c++) {
            if (dueno[c] == TableroRapido.VACIA) {
                return false;
            }
        }
        return true;
    }

    // Getters
    @Override
    public String getNombre() {
        return nombre;
    }

    /** @return cuántas simulaciones hizo en la última decisión */
    public int getSimulaciones() {
        return simulaciones;
    }

    /** @return la probabilidad de ganar (0 a 1) que estimó para la jugada elegida en la última decisión */
    public double getProbabilidad() {
        return probabilidad;
    }

    // Clases auxiliares
    /** Un nodo del árbol: una posición, a la que se llega con una jugada. */
    private static final class Nodo {

        // Atributos
        private final int jugada;     // la que lleva a este nodo (PASE o una casilla)
        private final int turno;      // a quién le toca en este nodo
        private List<Nodo> hijos;     // null hasta que se expande
        private int visitas;
        private double victorias;     // para el color que jugó "jugada" (el contrario de turno)
        private int visitasRave;
        private double victoriasRave;

        // Constructores
        private Nodo(int jugada, int turno) {
            this.jugada = jugada;
            this.turno = turno;
        }

        // Metodos
        /**
         * Crea los hijos: una por cada jugada legal que no rellene un ojo propio, más pasar.
         * Cada hijo empieza con un conocimiento previo de táctica básica y de patrones (ver valorPrevio).
         *
         * @return true si tiene algún hijo
         */
        private boolean expandir(TableroRapido t, Patrones patrones) {
            hijos = new ArrayList<>();
            int siguiente = TableroRapido.opuesto(turno);
            for (int c = 0; c < t.getCasillas(); c++) {
                if (t.esLegal(c) && !t.esOjo(c, turno)) {
                    Nodo hijo = new Nodo(c, siguiente);
                    double previo = valorPrevio(t, c, turno, patrones);
                    hijo.visitasRave = PESO_PREVIO;
                    hijo.victoriasRave = PESO_PREVIO * previo;
                    hijos.add(hijo);
                }
            }
            hijos.add(new Nodo(PASE, siguiente));
            return true;
        }

        /**
         * Conocimiento previo de una jugada, sin jugarla (tiene que ser rápido): 0,9 si captura o
         * salva un grupo propio en atari, 0,1 si se mete en atari sin capturar y, si nada de eso,
         * según su patrón: de 0,2 (patrón muy malo) a 0,8 (muy bueno), 0,5 si es normal o sin patrones.
         */
        private static double valorPrevio(TableroRapido t, int c, int quien, Patrones patrones) {
            int rival = TableroRapido.opuesto(quien);
            int vacias = 0;
            boolean captura = false;
            boolean salva = false;
            boolean seUneAUnGrupoConLibertades = false;
            for (int v : t.getVecinos(c)) {
                int color = t.get(v);
                if (color == TableroRapido.VACIA) {
                    vacias++;
                } else if (color == rival && t.libertades(v, 2) == 1) {
                    captura = true;   // c es su última libertad
                } else if (color == quien) {
                    int libertades = t.libertades(v, 3);
                    if (libertades == 1) {
                        salva = true;
                    } else if (libertades >= 3) {
                        seUneAUnGrupoConLibertades = true;
                    }
                }
            }
            if (captura) {
                return 0.9;
            }
            if (salva && (vacias >= 2 || seUneAUnGrupoConLibertades)) {
                return 0.9;
            }
            if (vacias <= 1 && !seUneAUnGrupoConLibertades) {
                return 0.1;   // se queda con una libertad (o ninguna propia): autoatari
            }
            double peso = patrones.peso(t, c, quien);
            return 0.5 + 0.3 * (peso - 1) / (peso + 1);
        }

        /** El hijo con más valor UCT: mezcla del valor real y el de RAVE, más el premio a explorar. */
        private Nodo mejorHijoUCT() {
            Nodo mejor = null;
            double mejorValor = Double.NEGATIVE_INFINITY;
            double logPadre = Math.log(visitas + 1);
            for (Nodo h : hijos) {
                // Sin visitas se supone neutral (0,5); si no, pasar (que no tiene RAVE) no se probaría nunca
                double real = h.visitas > 0 ? h.victorias / h.visitas : 0.5;
                double rave = h.visitasRave > 0 ? h.victoriasRave / h.visitasRave : 0.5;
                // Pasar no ocupa ninguna casilla, así que no tiene valor RAVE: solo cuenta su valor real
                double beta = h.jugada == PASE ? 0
                        : Math.sqrt(EQUIVALENCIA_RAVE / (3.0 * h.visitas + EQUIVALENCIA_RAVE));
                double valor = (1 - beta) * real + beta * rave
                        + EXPLORACION * Math.sqrt(logPadre / (h.visitas + 1));
                if (valor > mejorValor) {
                    mejorValor = valor;
                    mejor = h;
                }
            }
            return mejor;
        }

        /** Suma una visita y, si ganó el color que jugó para llegar aquí, una victoria. */
        private void sumar(int ganador) {
            visitas++;
            int quienJugo = TableroRapido.opuesto(turno);
            if (ganador == quienJugo) {
                victorias++;
            } else if (ganador == TableroRapido.VACIA) {
                victorias += 0.5;
            }
        }

        /** RAVE: los hijos cuya casilla jugó primero el color al que le toca aquí suman la simulación. */
        private void sumarRave(int[] primero, int ganador) {
            if (hijos == null) {
                return;
            }
            for (Nodo h : hijos) {
                if (h.jugada >= 0 && primero[h.jugada] == turno) {
                    h.visitasRave++;
                    if (ganador == turno) {
                        h.victoriasRave++;
                    } else if (ganador == TableroRapido.VACIA) {
                        h.victoriasRave += 0.5;
                    }
                }
            }
        }

        // Getters
        private int getJugada() {
            return jugada;
        }

        private int getTurno() {
            return turno;
        }

        private int getVisitas() {
            return visitas;
        }

        /** @return la proporción de victorias, o 0 si no se ha visitado */
        private double getValor() {
            return visitas == 0 ? 0 : victorias / visitas;
        }

        private boolean tieneHijos() {
            return hijos != null && !hijos.isEmpty();
        }

        private List<Nodo> getHijos() {
            return hijos;
        }
    }
}