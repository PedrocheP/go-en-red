package es.uclm.go.common.model;

/**
 * Puntuación final de una partida. Los puntos de las blancas ya incluyen el komi.
 */

public final class Score {

    // Atributos
    private final double negras;
    private final double blancas;

    // Constructores
    public Score(double negras, double blancas) {
        this.negras = negras;
        this.blancas = blancas;
    }

    // Metodos
    @Override
    public String toString() {
        return "Score[negras=" + negras + ", blancas=" + blancas + "]";
    }

    // Getters
    public double getNegras() {
        return negras;
    }

    public double getBlancas() {
        return blancas;
    }

    /** Color ganador, o VACIA si hay empate (solo posible con komi entero). */
    public Piedra getGanador() {
        if (negras > blancas) {
            return Piedra.NEGRA;
        }
        if (blancas > negras) {
            return Piedra.BLANCA;
        }
        return Piedra.VACIA;
    }
}
