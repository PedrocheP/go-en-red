package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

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
 * <p>
 * Puede pensar con varios hilos a la vez, de dos formas:
 * <ul>
 *   <li><b>Árbol compartido</b> (la que usan los niveles del juego): todos los hilos hacen crecer
 *       el mismo árbol. Para que no bajen todos por el mismo camino, cada hilo cuenta la visita al
 *       bajar, antes de saber el resultado ("pérdida virtual"). Los contadores se actualizan sin
 *       cerrojo: alguna suma se pierde cuando dos hilos tocan el mismo nodo a la vez, pero son
 *       estadísticas y no importa; solo la expansión de un nodo lleva cerrojo.</li>
 *   <li><b>En la raíz</b>: cada hilo hace crecer su propio árbol y al final se suman las raíces.</li>
 * </ul>
 * Medido en 9x9 a 300 ms por jugada contra la versión de un hilo, con 8 hilos: el árbol compartido
 * ganó 17 de 20 partidas; en la raíz, 12 de 20 (cada árbol se queda poco profundo).
 * <p>
 * Además, de las simulaciones se saca un <b>mapa de propiedad</b>: para cada casilla, con qué
 * frecuencia acaba siendo de las negras o de las blancas. Sirve para estimar el territorio.
 */
public final class IAMonteCarlo implements IAConVisitas {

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
    /** Cada cuántas simulaciones se apunta quién es dueño de cada casilla (apuntarlo en todas cuesta tiempo). */
    private static final int CADA_CUANTAS_PROPIEDAD = 4;
    /** Hilos que usan los niveles del juego: todos los núcleos menos uno (para la ventana), hasta 8. */
    public static final int HILOS_POR_DEFECTO =
            Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));

    // Atributos
    private final Random azar;
    private final int maximoSimulaciones;
    private final String nombre;
    private final Patrones patrones;
    private final int hilos;
    private final boolean arbolCompartido;
    private volatile int simulaciones;            // de la última decisión, sumando todos los hilos
    private volatile double probabilidad = 0.5;   // de ganar con la jugada elegida, según la última búsqueda
    /** Mapa de propiedad de la última decisión: [x][y] de -1 (blancas) a +1 (negras); null si aún no hay. */
    private volatile double[][] propiedad;
    /** Visitas de cada jugada de la raíz en la última decisión (la última posición es pasar); null si aún no hay. */
    private volatile int[] visitasRaiz;

    // Constructores
    /** Nivel Normal: piensa el tiempo que se le dé, con varios hilos. */
    public IAMonteCarlo() {
        this(new Random(), Integer.MAX_VALUE, "Normal", Patrones.uniformes(), HILOS_POR_DEFECTO, true);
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
     * Con un solo hilo: con la misma semilla y un máximo de simulaciones, juega siempre igual.
     *
     * @param azar               el generador de números aleatorios (con semilla fija se repite)
     * @param maximoSimulaciones además del tiempo, como mucho cuántas simulaciones por jugada
     * @param nombre             el nombre que se muestra
     * @param patrones           los patrones 3x3 que usa (uniformes = como no usarlos)
     */
    public IAMonteCarlo(Random azar, int maximoSimulaciones, String nombre, Patrones patrones) {
        this(azar, maximoSimulaciones, nombre, patrones, 1);
    }

    /**
     * @param azar               el generador de números aleatorios
     * @param maximoSimulaciones además del tiempo, como mucho cuántas simulaciones por jugada (entre todos los hilos)
     * @param nombre             el nombre que se muestra
     * @param patrones           los patrones 3x3 que usa (uniformes = como no usarlos)
     * @param hilos              cuántos hilos piensan a la vez (1 = sin hilos extra); cada uno con su árbol
     * @throws IllegalArgumentException si hilos es menor que 1
     */
    public IAMonteCarlo(Random azar, int maximoSimulaciones, String nombre, Patrones patrones, int hilos) {
        this(azar, maximoSimulaciones, nombre, patrones, hilos, false);
    }

    /**
     * @param arbolCompartido false: cada hilo hace crecer su árbol y al final se suman las raíces;
     *                        true: todos los hilos hacen crecer el mismo árbol (con pérdida virtual)
     * @see #IAMonteCarlo(Random, int, String, Patrones, int)
     */
    public IAMonteCarlo(Random azar, int maximoSimulaciones, String nombre, Patrones patrones, int hilos,
                        boolean arbolCompartido) {
        if (hilos < 1) {
            throw new IllegalArgumentException("Hace falta al menos un hilo.");
        }
        this.hilos = hilos;
        this.arbolCompartido = arbolCompartido && hilos > 1;
        this.azar = azar;
        this.maximoSimulaciones = maximoSimulaciones;
        this.nombre = nombre;
        this.patrones = patrones;
    }

    // Metodos
    /** @return una IA del nivel Difícil: con los patrones aprendidos y sin máximo de simulaciones */
    public static IAMonteCarlo dificil() {
        return new IAMonteCarlo(new Random(), Integer.MAX_VALUE, "Difícil", Patrones.aprendidos(),
                HILOS_POR_DEFECTO, true);
    }

    /**
     * Piensa hasta que se acaba el tiempo, llega al máximo de simulaciones o se interrumpe el
     * hilo (por ejemplo, porque la partida ha terminado): entonces juega lo mejor que tenga.
     * Con varios hilos, el árbol 0 crece en el hilo que llama y los demás en hilos aparte, que
     * paran en cuanto para él.
     */
    @Override
    public Optional<Point> decidir(GameState estado, long tiempoMs) {
        long limite = System.nanoTime() + tiempoMs * 1_000_000;
        TableroRapido inicio = TableroRapido.desde(estado);
        AtomicBoolean parar = new AtomicBoolean();
        Busqueda[] busquedas = new Busqueda[hilos];
        Nodo compartida = null;
        if (arbolCompartido) {
            compartida = new Nodo(PASE, inicio.getTurno());
            compartida.expandir(inicio, patrones);
        }
        for (int i = 0; i < hilos; i++) {
            // El reparto del máximo: entre todos suman exactamente maximoSimulaciones
            int maximo = maximoSimulaciones == Integer.MAX_VALUE ? Integer.MAX_VALUE
                    : maximoSimulaciones / hilos + (i < maximoSimulaciones % hilos ? 1 : 0);
            busquedas[i] = new Busqueda(inicio, i == 0 ? azar : new Random(azar.nextLong()), maximo, compartida);
        }
        List<Thread> ayudantes = new ArrayList<>();
        for (int i = 1; i < hilos; i++) {
            Busqueda b = busquedas[i];
            Thread t = new Thread(() -> b.pensar(limite, parar), "IA Monte Carlo " + i);
            t.setDaemon(true);
            t.start();
            ayudantes.add(t);
        }
        busquedas[0].pensar(limite, parar);
        if (!busquedas[0].haHechoSuParte()) {
            parar.set(true);   // el hilo 0 ha parado por tiempo o interrupción: paran todos
        }
        esperar(ayudantes);

        int total = 0;
        for (Busqueda b : busquedas) {
            total += b.simulaciones;
        }
        simulaciones = total;
        propiedad = juntarPropiedad(inicio, busquedas);
        Nodo raiz = arbolCompartido ? compartida : juntarRaices(inicio, busquedas);
        visitasRaiz = contarVisitas(inicio, raiz);
        return elegirJugada(estado, inicio, raiz);
    }

    /** Espera a que acaben los hilos ayudantes, aunque interrumpan al que llama (se respeta la interrupción). */
    private static void esperar(List<Thread> ayudantes) {
        boolean interrumpido = false;
        for (Thread t : ayudantes) {
            while (t.isAlive()) {
                try {
                    t.join();
                } catch (InterruptedException e) {
                    interrumpido = true;   // ya se les ha pedido parar: acaban enseguida
                }
            }
        }
        if (interrumpido) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Una raíz con las jugadas de la raíz de todos los árboles, sumando sus visitas y victorias.
     * Con un solo árbol es su propia raíz.
     */
    private static Nodo juntarRaices(TableroRapido inicio, Busqueda[] busquedas) {
        if (busquedas.length == 1) {
            return busquedas[0].raiz;
        }
        Nodo junta = new Nodo(PASE, inicio.getTurno());
        junta.hijos = new ArrayList<>();
        Map<Integer, Nodo> porJugada = new HashMap<>();
        for (Busqueda b : busquedas) {
            junta.visitas += b.raiz.visitas;
            for (Nodo h : b.raiz.getHijos()) {
                Nodo suma = porJugada.computeIfAbsent(h.jugada, j -> {
                    Nodo nuevo = new Nodo(j, h.turno);
                    junta.hijos.add(nuevo);
                    return nuevo;
                });
                suma.visitas += h.visitas;
                suma.victorias += h.victorias;
            }
        }
        return junta;
    }

    /** Las visitas de cada hijo de la raíz: una posición por casilla y la última para pasar. */
    private static int[] contarVisitas(TableroRapido inicio, Nodo raiz) {
        int[] visitas = new int[inicio.getCasillas() + 1];
        for (Nodo h : raiz.getHijos()) {
            visitas[h.getJugada() == PASE ? inicio.getCasillas() : h.getJugada()] += Math.max(0, h.getVisitas());
        }
        return visitas;
    }

    /** El mapa de propiedad de todos los árboles: [x][y] de -1 (siempre blancas) a +1 (siempre negras). */
    private static double[][] juntarPropiedad(TableroRapido inicio, Busqueda[] busquedas) {
        int casillas = inicio.getCasillas();
        int tamano = (int) Math.round(Math.sqrt(casillas));
        double[][] mapa = new double[tamano][tamano];
        long muestras = 0;
        long[] saldo = new long[casillas];   // veces de negras menos veces de blancas
        for (Busqueda b : busquedas) {
            muestras += b.muestrasPropiedad;
            for (int c = 0; c < casillas; c++) {
                saldo[c] += b.saldoPropiedad[c];
            }
        }
        if (muestras == 0) {
            return mapa;
        }
        for (int c = 0; c < casillas; c++) {
            Point p = inicio.punto(c);
            mapa[p.getX()][p.getY()] = (double) saldo[c] / muestras;
        }
        return mapa;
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
    private static void retropropagar(List<Nodo> camino, Simulador.Registro registro, int[] primero, int ganador,
                                      boolean contarVisita) {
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
            nodo.sumar(ganador, contarVisita);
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

    /**
     * @return el mapa de propiedad de la última decisión, [x][y] de -1 (la casilla acaba siempre
     *         siendo de las blancas) a +1 (siempre de las negras); null si aún no ha pensado
     */
    public double[][] getPropiedad() {
        return propiedad;
    }

    @Override
    public int[] getVisitasRaiz() {
        int[] v = visitasRaiz;
        return v == null ? null : v.clone();
    }

    /** @return cuántos hilos piensan a la vez */
    public int getHilos() {
        return hilos;
    }

    /** @return la probabilidad de ganar (0 a 1) que estimó para la jugada elegida en la última decisión */
    public double getProbabilidad() {
        return probabilidad;
    }

    // Clases auxiliares
    /** Un árbol y todo lo que necesita para crecer; cada hilo usa el suyo. */
    private final class Busqueda {

        // Atributos
        private final TableroRapido inicio;
        private final Nodo raiz;
        private final boolean compartido;   // el árbol es de todos los hilos: pérdida virtual y expansión con cerrojo
        private final Simulador simulador;
        private final Simulador.Registro registro;
        private final int[] primero;
        private final List<Nodo> camino = new ArrayList<>();
        private final int maximo;
        private final int[] dueno;
        private final long[] saldoPropiedad;
        private long muestrasPropiedad;
        private int simulaciones;

        // Constructores
        /**
         * @param compartida la raíz del árbol común, ya expandida; null para que tenga su propio árbol
         */
        private Busqueda(TableroRapido inicio, Random azar, int maximo, Nodo compartida) {
            this.inicio = inicio;
            this.maximo = maximo;
            this.compartido = compartida != null;
            if (compartida != null) {
                this.raiz = compartida;
            } else {
                this.raiz = new Nodo(PASE, inicio.getTurno());
                raiz.expandir(inicio, patrones);
            }
            this.simulador = new Simulador(azar, inicio.getCasillas());
            this.registro = new Simulador.Registro(inicio.getCasillas() * 3 + 400);
            this.primero = new int[inicio.getCasillas()];
            this.dueno = new int[inicio.getCasillas()];
            this.saldoPropiedad = new long[inicio.getCasillas()];
        }

        // Metodos
        /** @return true si ha hecho todas las simulaciones que le tocaban */
        private boolean haHechoSuParte() {
            return simulaciones >= maximo;
        }

        /** Simula hasta que se acaba el tiempo, llega a su máximo, alguien pide parar o se interrumpe su hilo. */
        private void pensar(long limite, AtomicBoolean parar) {
            while (simulaciones < maximo && System.nanoTime() < limite && !parar.get()
                    && !Thread.currentThread().isInterrupted()) {
                unaSimulacion();
                simulaciones++;
            }
        }

        /** Selección, expansión, simulación y retropropagación una vez. */
        private void unaSimulacion() {
            TableroRapido t = inicio.copiar();
            registro.vaciar();
            camino.clear();
            entrar(raiz);
            Nodo nodo = raiz;
            boolean terminada = false;
            // Selección: se baja mientras el nodo ya tenga hijos
            while (nodo.tieneHijos() && !terminada) {
                Nodo hijo = nodo.mejorHijoUCT();
                aplicar(t, hijo.getJugada());
                registro.anadir(hijo.getJugada(), nodo.getTurno());
                entrar(hijo);
                nodo = hijo;
                terminada = t.getPasesConsecutivos() >= 2;
            }
            boolean apuntarDueno = simulaciones % CADA_CUANTAS_PROPIEDAD == 0;
            int ganador;
            if (terminada) {
                ganador = Simulador.ganador(t);   // dos pases seguidos en el árbol: la partida acaba aquí
                if (apuntarDueno) {
                    t.propietarios(dueno);
                }
            } else {
                // Expansión: un nodo que ya se ha visitado una vez crea sus hijos y se baja a uno.
                // Con el árbol compartido, la visita de esta pasada ya está contada (pérdida virtual)
                if (nodo.getVisitas() > (compartido ? 1 : 0) && expandir(nodo, t)) {
                    Nodo hijo = nodo.mejorHijoUCT();
                    aplicar(t, hijo.getJugada());
                    registro.anadir(hijo.getJugada(), nodo.getTurno());
                    entrar(hijo);
                }
                ganador = simulador.simular(t, registro, apuntarDueno ? dueno : null);
            }
            if (apuntarDueno) {
                muestrasPropiedad++;
                for (int c = 0; c < dueno.length; c++) {
                    if (dueno[c] == TableroRapido.NEGRA) {
                        saldoPropiedad[c]++;
                    } else if (dueno[c] == TableroRapido.BLANCA) {
                        saldoPropiedad[c]--;
                    }
                }
            }
            retropropagar(camino, registro, primero, ganador, !compartido);
        }

        /**
         * Añade el nodo al camino. Con el árbol compartido se le cuenta ya la visita, como si
         * hubiera perdido ("pérdida virtual"): así los demás hilos prefieren otros caminos
         * mientras este simula, en lugar de repetir todos el mismo.
         */
        private void entrar(Nodo nodo) {
            camino.add(nodo);
            if (compartido) {
                nodo.visitas++;
            }
        }

        /** Expande el nodo; con el árbol compartido, solo uno de los hilos (el primero que llega). */
        private boolean expandir(Nodo nodo, TableroRapido t) {
            if (!compartido) {
                return nodo.expandir(t, patrones);
            }
            synchronized (nodo) {
                if (nodo.hijos == null) {
                    nodo.expandir(t, patrones);
                }
            }
            return nodo.tieneHijos();
        }
    }

    /** Un nodo del árbol: una posición, a la que se llega con una jugada. */
    private static final class Nodo {

        // Atributos
        private final int jugada;     // la que lleva a este nodo (PASE o una casilla)
        private final int turno;      // a quién le toca en este nodo
        private volatile List<Nodo> hijos;   // null hasta que se expande; se publica ya completo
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
            List<Nodo> hijos = new ArrayList<>();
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
            this.hijos = hijos;   // con el árbol compartido, los demás hilos lo ven ya lleno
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

        /**
         * Suma una visita y, si ganó el color que jugó para llegar aquí, una victoria.
         *
         * @param contarVisita false si la visita ya se contó al bajar (pérdida virtual)
         */
        private void sumar(int ganador, boolean contarVisita) {
            if (contarVisita) {
                visitas++;
            }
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
