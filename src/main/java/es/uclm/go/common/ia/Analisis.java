package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;

import java.util.Optional;
import java.util.Random;

/**
 * Lo que la IA opina de una posición: quién va ganando, cuál sería su jugada y de quién acabará
 * siendo cada casilla. Se obtiene pensando un rato con IAMonteCarlo (con varios hilos y los
 * patrones del nivel Difícil). Es inmutable.
 */
public final class Analisis {

    // Atributos
    private final double probabilidadNegras;
    private final Point mejor;            // null si lo mejor es pasar
    private final double[][] propiedad;
    private final int simulaciones;
    private final int numeroJugada;

    // Constructores
    /**
     * @param probabilidadNegras probabilidad de que ganen las negras, de 0 a 1
     * @param mejor              la jugada que haría la IA, o null si pasaría
     * @param propiedad          [x][y] de -1 (blancas) a +1 (negras)
     * @param simulaciones       cuántas partidas simuló
     * @param numeroJugada       el número de jugada de la posición analizada
     */
    public Analisis(double probabilidadNegras, Point mejor, double[][] propiedad, int simulaciones, int numeroJugada) {
        this.probabilidadNegras = probabilidadNegras;
        this.mejor = mejor;
        this.propiedad = copiar(propiedad);
        this.simulaciones = simulaciones;
        this.numeroJugada = numeroJugada;
    }

    // Metodos
    /**
     * Analiza una posición. Tarda lo que se le diga (o menos, si se interrumpe el hilo).
     * Una partida ya terminada no se analiza: el resultado es seguro.
     *
     * @param estado   la posición (no se modifica)
     * @param tiempoMs cuánto pensar
     * @return el análisis
     */
    public static Analisis analizar(GameState estado, long tiempoMs) {
        int tamano = estado.getTablero().getTamano();
        if (estado.getFase() == GameState.Fase.TERMINADA) {
            double p = estado.getGanador() == Piedra.NEGRA ? 1 : estado.getGanador() == Piedra.BLANCA ? 0 : 0.5;
            return new Analisis(p, null, new double[tamano][tamano], 0, estado.getNumeroJugada());
        }
        IAMonteCarlo ia = new IAMonteCarlo(new Random(), Integer.MAX_VALUE, "Análisis", Patrones.aprendidos(),
                IAMonteCarlo.HILOS_POR_DEFECTO, true);
        Optional<Point> jugada = ia.decidir(estado, tiempoMs);
        // getProbabilidad() es la de quien tiene el turno
        double p = ia.getProbabilidad();
        double negras = estado.getTurno() == Piedra.NEGRA ? p : 1 - p;
        double[][] mapa = ia.getPropiedad() == null ? new double[tamano][tamano] : ia.getPropiedad();
        return new Analisis(negras, jugada.orElse(null), mapa, ia.getSimulaciones(), estado.getNumeroJugada());
    }

    private static double[][] copiar(double[][] m) {
        double[][] copia = new double[m.length][];
        for (int i = 0; i < m.length; i++) {
            copia[i] = m[i].clone();
        }
        return copia;
    }

    // Getters
    /** @return la probabilidad de que ganen las negras, de 0 a 1 */
    public double getProbabilidadNegras() {
        return probabilidadNegras;
    }

    /** @return la jugada que haría la IA; vacío si pasaría */
    public Optional<Point> getMejor() {
        return Optional.ofNullable(mejor);
    }

    /** @return una copia del mapa de propiedad, [x][y] de -1 (blancas) a +1 (negras) */
    public double[][] getPropiedad() {
        return copiar(propiedad);
    }

    public int getSimulaciones() {
        return simulaciones;
    }

    /** @return el número de jugada de la posición analizada (para saber si sigue siendo la actual) */
    public int getNumeroJugada() {
        return numeroJugada;
    }
}
