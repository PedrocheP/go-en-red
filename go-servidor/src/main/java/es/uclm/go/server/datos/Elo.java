package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;

/**
 * Cálculo de la puntuación Elo. Tras cada partida, cada jugador gana o pierde puntos
 * según lo que se esperaba de él: ganar a alguien mucho más fuerte da muchos puntos;
 * ganar a alguien mucho más débil, casi ninguno.
 */
public final class Elo {

    // Constantes
    /** Cuánto puede cambiar el Elo en una partida (el valor habitual para jugadores nuevos). */
    public static final int K = 32;
    /** Puntuación de una victoria, un empate y una derrota. */
    public static final double VICTORIA = 1;
    public static final double EMPATE = 0.5;
    public static final double DERROTA = 0;

    // Constructores
    private Elo() {
    }

    // Metodos
    /**
     * Probabilidad de que un jugador gane a otro, según sus Elo.
     *
     * @return un valor entre 0 y 1 (0.5 si tienen el mismo Elo)
     */
    public static double esperado(int propio, int rival) {
        return 1 / (1 + Math.pow(10, (rival - propio) / 400.0));
    }

    /**
     * Nuevo Elo de un jugador después de una partida.
     *
     * @param propio     su Elo antes de la partida
     * @param rival      el Elo del rival antes de la partida
     * @param puntuacion {@link #VICTORIA}, {@link #EMPATE} o {@link #DERROTA}
     * @return el Elo redondeado al entero más cercano
     */
    public static int nuevo(int propio, int rival, double puntuacion) {
        return (int) Math.round(propio + K * (puntuacion - esperado(propio, rival)));
    }

    /**
     * Puntuación de un color en una partida.
     *
     * @param ganador NEGRA, BLANCA o VACIA si fue empate
     * @param color   el color del jugador (NEGRA o BLANCA)
     * @return {@link #VICTORIA}, {@link #EMPATE} o {@link #DERROTA}
     */
    public static double puntuacion(Piedra ganador, Piedra color) {
        if (ganador == Piedra.VACIA) {
            return EMPATE;
        }
        return ganador == color ? VICTORIA : DERROTA;
    }
}
