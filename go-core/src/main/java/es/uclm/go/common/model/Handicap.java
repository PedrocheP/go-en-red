package es.uclm.go.common.model;

import java.util.ArrayList;
import java.util.List;

/**
 * El hándicap: piedras de ventaja que las negras tienen puestas en el tablero antes de empezar,
 * para igualar una partida entre jugadores de distinto nivel. Van en los puntos marcados del
 * tablero (hoshi), en el orden tradicional, y después empiezan las blancas.
 */
public final class Handicap {

    // Constantes
    /** Con una sola piedra no hay hándicap: sería lo mismo que empezar jugando. */
    public static final int MINIMO = 2;
    public static final int MAXIMO = 9;

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private Handicap() {
    }

    // Metodos
    /**
     * @param piedras el número de piedras de ventaja
     * @return true si es un hándicap válido: 0 (sin ventaja) o de 2 a 9
     */
    public static boolean esValido(int piedras) {
        return piedras == 0 || (piedras >= MINIMO && piedras <= MAXIMO);
    }

    /**
     * Dónde van las piedras de ventaja.
     *
     * @param tamano  el tamaño del tablero (9, 13 o 19)
     * @param piedras cuántas piedras: 0 o de 2 a 9
     * @return las casillas, sin repetir (lista vacía si no hay ventaja)
     * @throws IllegalArgumentException si el número de piedras no es válido
     */
    public static List<Point> casillas(int tamano, int piedras) {
        if (!esValido(piedras)) {
            throw new IllegalArgumentException("El hándicap debe ser 0 o de " + MINIMO + " a " + MAXIMO + " piedras.");
        }
        // La línea de los puntos marcados: la tercera en 9x9 y la cuarta en los tableros grandes
        int cerca = tamano < 13 ? 2 : 3;
        int lejos = tamano - 1 - cerca;
        int medio = tamano / 2;
        Point[] esquinas = {new Point(lejos, cerca), new Point(cerca, lejos), new Point(lejos, lejos),
                new Point(cerca, cerca)};
        Point[] lados = {new Point(cerca, medio), new Point(lejos, medio), new Point(medio, cerca),
                new Point(medio, lejos)};
        Point centro = new Point(medio, medio);

        List<Point> casillas = new ArrayList<>();
        for (int i = 0; i < Math.min(piedras, 4); i++) {
            casillas.add(esquinas[i]);
        }
        // Con 5, 7 y 9 piedras una va al centro; el resto, a los lados (primero izquierda y derecha)
        int enLosLados = Math.max(0, piedras - 4) / 2 * 2;
        for (int i = 0; i < enLosLados; i++) {
            casillas.add(lados[i]);
        }
        if (piedras > 4 && piedras % 2 != 0) {
            casillas.add(centro);
        }
        return casillas;
    }
}
