package es.uclm.go.common.model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Set;

/**
 * Recuento por área (reglas chinas): cada jugador suma sus piedras en el tablero más
 * las intersecciones vacías rodeadas solo por sus piedras. Blanco suma además el komi.
 */
public final class ScoreCalculator {

    // Constructores
    private ScoreCalculator() { }

    // Metodos
    /**
     * @param original tablero al terminar la partida (no se modifica)
     * @param muertas  piedras que los jugadores han marcado como muertas
     * @param komi     compensación para blanco
     */

    public static Score calcular(Board original, Set<Point> muertas, double komi) {
        // Trabajamos sobre una copia para no tocar el tablero real
        Board b = original.copia();
        for (Point p : muertas) {
            if (b.dentro(p)) {
                b.set(p, Piedra.VACIA);
            }
        }

        int n = b.getTamano();
        int negras = 0;
        int blancas = 0;
        boolean[][] visitado = new boolean[n][n];

        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                Piedra c = b.get(x, y);
                if (c == Piedra.NEGRA) {
                    negras++;
                } else if (c == Piedra.BLANCA) {
                    blancas++;
                } else if (!visitado[x][y]) {
                    // Casilla vacía nueva: inundamos su región y anotamos qué colores la rodean
                    Set<Piedra> bordes = EnumSet.noneOf(Piedra.class);
                    int tamanoRegion = 0;
                    Deque<Point> pendientes = new ArrayDeque<>();
                    pendientes.add(new Point(x, y));
                    visitado[x][y] = true;

                    while (!pendientes.isEmpty()) {
                        Point actual = pendientes.poll();
                        tamanoRegion++;
                        for (Point v : b.vecinos(actual)) {
                            Piedra cv = b.get(v);
                            if (cv == Piedra.VACIA) {
                                if (!visitado[v.getX()][v.getY()]) {
                                    visitado[v.getX()][v.getY()] = true;
                                    pendientes.add(v);
                                }
                            } else {
                                bordes.add(cv);
                            }
                        }
                    }

                    // Solo es territorio si la rodea un único color
                    if (bordes.equals(EnumSet.of(Piedra.NEGRA))) {
                        negras += tamanoRegion;
                    } else if (bordes.equals(EnumSet.of(Piedra.BLANCA))) {
                        blancas += tamanoRegion;
                    }
                }
            }
        }
        return new Score(negras, blancas + komi);
    }
}
