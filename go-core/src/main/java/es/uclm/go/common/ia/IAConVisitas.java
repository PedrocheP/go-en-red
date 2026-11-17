package es.uclm.go.common.ia;

/**
 * Una IA que decide con una búsqueda en árbol y puede decir cuántas veces visitó cada jugada de
 * la raíz en su última decisión. Es lo que aprende la red neuronal: la jugada que se explora
 * mucho suele ser buena (ver GeneradorPartidas).
 */
public interface IAConVisitas extends JugadorIA {

    /**
     * @return las visitas de la última decisión: una posición por casilla (y * tamaño + x) y la
     *         última para pasar; null si aún no ha decidido nada. Es una copia.
     */
    int[] getVisitasRaiz();
}
