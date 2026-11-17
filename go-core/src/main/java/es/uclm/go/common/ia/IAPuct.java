package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * IA del nivel Experta: búsqueda en árbol guiada por una red neuronal, como AlphaGo Zero (PUCT).
 * <p>
 * Se parece a IAMonteCarlo, pero sin simulaciones al azar:
 * <ul>
 *   <li>Al llegar a una posición nueva, la red dice lo buena que es (valor) y qué jugadas
 *       merece la pena mirar (política). Ese valor es lo que se sube por el camino.</li>
 *   <li>Para bajar se elige la jugada con más Q + U: Q es lo bien que ha ido, y U, un premio que
 *       crece con la política de la jugada y baja cuanto más se ha mirado:
 *       {@code U = C_PUCT * P * sqrt(visitas del padre) / (1 + visitas)}.</li>
 * </ul>
 * Así mira muchas menos posiciones que IAMonteCarlo (cientos en vez de cientos de miles), pero
 * cada una con mucho más criterio. Juega la jugada más visitada.
 * <p>
 * Con varios hilos, todos hacen crecer el mismo árbol con "pérdida virtual" (como IAMonteCarlo);
 * aquí los contadores de cada nodo van con cerrojo, que es barato al lado de evaluar la red.
 * <p>
 * La red es de 9x9: en otros tamaños juega la IA de respaldo (el nivel Difícil).
 */
public final class IAPuct implements IAConVisitas {

    // Constantes
    /** Peso de la política en la exploración. */
    private static final double C_PUCT = 1.5;
    /** Una jugada aún sin visitar se supone así de peor que su padre ("first play urgency"). */
    private static final double REDUCCION_SIN_VISITAR = 0.2;
    /** Ruido de Dirichlet en la raíz al entrenar, para probar jugadas que la red aún no ve. */
    private static final double ALFA_DIRICHLET = 0.15;
    private static final double PESO_RUIDO = 0.25;
    /** Con el rival habiendo pasado, se pasa si el recuento ya da la victoria. */
    private static final int PASE_CODIGO = -1;

    // Atributos
    private final RedNeuronal red;
    private final int maximoVisitas;
    private final String nombre;
    private final int hilos;
    private final boolean conRuido;
    private final Random azar;
    private final JugadorIA respaldo;
    private volatile int visitas;                 // de la última decisión
    private volatile double probabilidad = 0.5;   // de ganar con la jugada elegida
    private volatile int[] visitasRaiz;

    // Constructores
    /**
     * @param red           la red que la guía
     * @param maximoVisitas además del tiempo, como mucho cuántas posiciones evalúa por jugada
     * @param nombre        el nombre que se muestra
     * @param hilos         cuántos hilos piensan a la vez
     * @param conRuido      true para entrenar: ruido en la raíz (no lo usa el juego)
     * @param azar          para el ruido
     * @param respaldo      la IA que juega si el tablero no es del tamaño de la red
     */
    public IAPuct(RedNeuronal red, int maximoVisitas, String nombre, int hilos, boolean conRuido, Random azar,
                  JugadorIA respaldo) {
        if (hilos < 1) {
            throw new IllegalArgumentException("Hace falta al menos un hilo.");
        }
        this.red = red;
        this.maximoVisitas = maximoVisitas;
        this.nombre = nombre;
        this.hilos = hilos;
        this.conRuido = conRuido;
        this.azar = azar;
        this.respaldo = respaldo;
    }

    // Metodos
    /** @return una IA del nivel Experta: la red incluida, sin máximo de visitas, con varios hilos */
    public static IAPuct experta() {
        return experta(IAMonteCarlo.HILOS_POR_DEFECTO);
    }

    /** @return una IA del nivel Experta con ese número de hilos */
    public static IAPuct experta(int hilos) {
        return new IAPuct(RedNeuronal.incluida(), Integer.MAX_VALUE, "Experta", hilos, false, new Random(),
                new IAMonteCarlo(new Random(), Integer.MAX_VALUE, "Experta", Patrones.aprendidos(), hilos, true));
    }

    /** @return una IA para generar partidas de entrenamiento: un hilo, un número fijo de visitas y ruido */
    public static IAPuct paraEntrenar(RedNeuronal red, int visitas, Random azar) {
        return new IAPuct(red, visitas, "Entrenamiento", 1, true, azar,
                new IAMonteCarlo(azar, visitas, "Respaldo"));
    }

    @Override
    public Optional<Point> decidir(GameState estado, long tiempoMs) {
        TableroRapido inicio = TableroRapido.desde(estado);
        if (inicio.getTamano() != red.getTamano()) {
            visitasRaiz = null;
            return respaldo.decidir(estado, tiempoMs);
        }
        long limite = System.nanoTime() + tiempoMs * 1_000_000;
        boolean[] legales = EntradaRed.legalesSegunReglas(estado, inicio);
        Nodo raiz = new Nodo(PASE_CODIGO, 0);
        float[] entrada = new float[EntradaRed.PLANOS * inicio.getCasillas()];
        EntradaRed.calcular(inicio, EntradaRed.ultimaDe(estado, inicio), legales, entrada);
        RedNeuronal.Evaluacion e = red.evaluar(entrada);
        raiz.expandir(inicio, legales, e.politica());
        raiz.sumar(e.valor());
        if (conRuido) {
            raiz.anadirRuido(azar);
        }
        AtomicBoolean parar = new AtomicBoolean();
        List<Thread> ayudantes = new ArrayList<>();
        for (int i = 1; i < hilos; i++) {
            Thread t = new Thread(() -> pensar(raiz, inicio, limite, parar), "IA Experta " + i);
            t.setDaemon(true);
            t.start();
            ayudantes.add(t);
        }
        pensar(raiz, inicio, limite, parar);
        parar.set(true);
        esperar(ayudantes);
        visitas = raiz.getVisitas();
        visitasRaiz = contarVisitas(inicio, raiz);
        return elegirJugada(estado, inicio, raiz);
    }

    /**
     * Repite bajadas hasta que se acaba el tiempo, se llega al máximo de visitas, otro hilo pide
     * parar o se interrumpe el hilo.
     */
    private void pensar(Nodo raiz, TableroRapido inicio, long limite, AtomicBoolean parar) {
        while (raiz.getVisitas() < maximoVisitas && System.nanoTime() < limite && !parar.get()
                && !Thread.currentThread().isInterrupted()) {
            unaBajada(raiz, inicio);
        }
    }

    /** Selección hasta una hoja, evaluación con la red (o con el recuento si la partida acabó) y subida. */
    private void unaBajada(Nodo raiz, TableroRapido inicio) {
        TableroRapido t = inicio.copiar();
        List<Nodo> camino = new ArrayList<>();
        Nodo nodo = raiz;
        camino.add(nodo);
        nodo.entrar();
        int ultima = TableroRapido.NINGUNA;
        while (nodo.estaExpandido() && t.getPasesConsecutivos() < 2) {
            Nodo hijo = nodo.mejorHijo();
            if (hijo.jugada == PASE_CODIGO) {
                t.pasar();
                ultima = TableroRapido.NINGUNA;
            } else {
                t.jugar(hijo.jugada);
                ultima = hijo.jugada;
            }
            hijo.entrar();
            camino.add(hijo);
            nodo = hijo;
        }
        double valor;   // para el que juega en "nodo"
        if (t.getPasesConsecutivos() >= 2) {
            double r = t.resultado();
            valor = r == 0 ? 0 : (r > 0) == (t.getTurno() == TableroRapido.NEGRA) ? 1 : -1;
        } else {
            boolean[] legales = new boolean[t.getCasillas()];
            for (int c = 0; c < legales.length; c++) {
                legales[c] = t.esLegal(c);
            }
            float[] entrada = new float[EntradaRed.PLANOS * t.getCasillas()];
            EntradaRed.calcular(t, ultima, legales, entrada);
            RedNeuronal.Evaluacion e = red.evaluar(entrada);
            nodo.expandir(t, legales, e.politica());
            valor = e.valor();
        }
        // Subida: cada nodo guarda el valor para quien jugó la jugada que lleva a él
        for (int i = camino.size() - 1; i >= 0; i--) {
            valor = -valor;
            camino.get(i).salir(valor);
        }
    }

    /** Espera a los hilos ayudantes (respetando la interrupción del que llama). */
    private static void esperar(List<Thread> ayudantes) {
        boolean interrumpido = false;
        for (Thread t : ayudantes) {
            while (t.isAlive()) {
                try {
                    t.join();
                } catch (InterruptedException e) {
                    interrumpido = true;
                }
            }
        }
        if (interrumpido) {
            Thread.currentThread().interrupt();
        }
    }

    private static int[] contarVisitas(TableroRapido inicio, Nodo raiz) {
        int[] v = new int[inicio.getCasillas() + 1];
        for (Nodo h : raiz.getHijos()) {
            v[h.jugada == PASE_CODIGO ? inicio.getCasillas() : h.jugada] = h.getVisitas();
        }
        return v;
    }

    /**
     * La jugada más visitada. Si el rival acaba de pasar y el recuento ya le da la victoria, pasa
     * (no hace falta seguir). Nunca pasa con la partida perdida si el rival ha pasado y hay algo mejor.
     */
    private Optional<Point> elegirJugada(GameState estado, TableroRapido inicio, Nodo raiz) {
        if (estado.getPasesConsecutivos() == 1) {
            double r = inicio.resultado();
            boolean ganaPasando = inicio.getTurno() == TableroRapido.NEGRA ? r > 0 : r < 0;
            if (ganaPasando) {
                probabilidad = 1;
                return Optional.empty();
            }
        }
        Nodo mejor = null;
        for (Nodo h : raiz.getHijos()) {
            if (mejor == null || h.getVisitas() > mejor.getVisitas()
                    || (h.getVisitas() == mejor.getVisitas() && h.prior > mejor.prior)) {
                mejor = h;
            }
        }
        if (mejor == null || mejor.jugada == PASE_CODIGO) {
            probabilidad = mejor == null ? 0.5 : (mejor.getValor() + 1) / 2;
            return Optional.empty();
        }
        probabilidad = (mejor.getValor() + 1) / 2;
        Point p = inicio.punto(mejor.jugada);
        return GoRules.esLegal(estado, estado.getTurno(), p) ? Optional.of(p) : Optional.empty();
    }

    // Getters
    @Override
    public String getNombre() {
        return nombre;
    }

    @Override
    public int[] getVisitasRaiz() {
        int[] v = visitasRaiz;
        return v == null ? null : v.clone();
    }

    /** @return cuántas posiciones miró en la última decisión */
    public int getVisitas() {
        return visitas;
    }

    /** @return la probabilidad de ganar (0 a 1) que estimó para la jugada elegida en la última decisión */
    public double getProbabilidad() {
        return probabilidad;
    }

    // Clases auxiliares
    /** Un nodo del árbol. Los contadores van con el cerrojo del propio nodo. */
    private static final class Nodo {

        // Atributos
        private final int jugada;     // la casilla, o PASE_CODIGO
        private final float prior;    // probabilidad que le dio la red al padre
        private volatile Nodo[] hijos;   // null hasta que se expande; se publica ya lleno
        private int visitas;
        private double suma;          // suma de valores para quien jugó "jugada"
        private int virtuales;        // bajadas en curso por aquí (cuentan como pérdidas)

        // Constructores
        private Nodo(int jugada, float prior) {
            this.jugada = jugada;
            this.prior = prior;
        }

        // Metodos
        /**
         * Crea los hijos con la política de la red (softmax solo entre las jugadas legales que no
         * rellenan un ojo propio, más pasar). Si otro hilo ya lo expandió, no hace nada.
         */
        private void expandir(TableroRapido t, boolean[] legales, float[] logits) {
            if (hijos != null) {
                return;
            }
            int n = t.getCasillas();
            int quien = t.getTurno();
            int[] jugadas = new int[n + 1];
            int cuantas = 0;
            for (int c = 0; c < n; c++) {
                if (legales[c] && !t.esOjo(c, quien)) {
                    jugadas[cuantas++] = c;
                }
            }
            jugadas[cuantas++] = PASE_CODIGO;
            double maximo = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < cuantas; i++) {
                maximo = Math.max(maximo, logits[indice(jugadas[i], n)]);
            }
            double[] p = new double[cuantas];
            double total = 0;
            for (int i = 0; i < cuantas; i++) {
                p[i] = Math.exp(logits[indice(jugadas[i], n)] - maximo);
                total += p[i];
            }
            Nodo[] nuevos = new Nodo[cuantas];
            for (int i = 0; i < cuantas; i++) {
                nuevos[i] = new Nodo(jugadas[i], (float) (p[i] / total));
            }
            synchronized (this) {
                if (hijos == null) {
                    hijos = nuevos;
                }
            }
        }

        private static int indice(int jugada, int casillas) {
            return jugada == PASE_CODIGO ? casillas : jugada;
        }

        /** Mezcla la política de los hijos con ruido de Dirichlet (solo para entrenar). */
        private void anadirRuido(Random azar) {
            Nodo[] h = hijos;
            double[] ruido = new double[h.length];
            double total = 0;
            for (int i = 0; i < h.length; i++) {
                ruido[i] = gamma(ALFA_DIRICHLET, azar);
                total += ruido[i];
            }
            Nodo[] nuevos = new Nodo[h.length];
            for (int i = 0; i < h.length; i++) {
                double mezcla = (1 - PESO_RUIDO) * h[i].prior + PESO_RUIDO * (total > 0 ? ruido[i] / total : 0);
                nuevos[i] = new Nodo(h[i].jugada, (float) mezcla);
            }
            hijos = nuevos;
        }

        /** Un número al azar de una distribución gamma(alfa, 1) (Marsaglia y Tsang). */
        private static double gamma(double alfa, Random azar) {
            if (alfa < 1) {
                return gamma(alfa + 1, azar) * Math.pow(azar.nextDouble(), 1 / alfa);
            }
            double d = alfa - 1.0 / 3;
            double c = 1 / Math.sqrt(9 * d);
            while (true) {
                double x = azar.nextGaussian();
                double v = 1 + c * x;
                if (v > 0) {
                    v = v * v * v;
                    double u = azar.nextDouble();
                    if (Math.log(u) < 0.5 * x * x + d - d * v + d * Math.log(v)) {
                        return d * v;
                    }
                }
            }
        }

        /** El hijo con más Q + U (con las bajadas en curso contando como pérdidas). */
        private Nodo mejorHijo() {
            Nodo[] h = hijos;
            double padreQ;
            int padreN;
            synchronized (this) {
                padreN = visitas + virtuales;
                padreQ = visitas > 0 ? -suma / visitas : 0;   // para el que juega aquí
            }
            double raiz = Math.sqrt(Math.max(1, padreN));
            Nodo mejor = h[0];
            double mejorValor = Double.NEGATIVE_INFINITY;
            for (Nodo hijo : h) {
                double q;
                int n;
                synchronized (hijo) {
                    n = hijo.visitas + hijo.virtuales;
                    q = n > 0 ? (hijo.suma - hijo.virtuales) / n : padreQ - REDUCCION_SIN_VISITAR;
                }
                double valor = q + C_PUCT * hijo.prior * raiz / (1 + n);
                if (valor > mejorValor) {
                    mejorValor = valor;
                    mejor = hijo;
                }
            }
            return mejor;
        }

        /** Empieza una bajada por aquí (pérdida virtual). */
        private synchronized void entrar() {
            virtuales++;
        }

        /** Termina la bajada: quita la pérdida virtual y suma el valor de verdad. */
        private synchronized void salir(double valor) {
            virtuales--;
            visitas++;
            suma += valor;
        }

        /** Primera visita de la raíz, sin bajada. */
        private synchronized void sumar(double valorParaElQueJuega) {
            visitas++;
            suma -= valorParaElQueJuega;
        }

        // Getters
        private boolean estaExpandido() {
            return hijos != null;
        }

        private Nodo[] getHijos() {
            return hijos == null ? new Nodo[0] : hijos;
        }

        private synchronized int getVisitas() {
            return visitas;
        }

        /** @return el valor medio para quien jugó la jugada (de -1 a 1) */
        private synchronized double getValor() {
            return visitas == 0 ? 0 : suma / visitas;
        }
    }
}
