package es.uclm.go.common.model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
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
     * Calcula la puntuación final por área.
     *
     * @param original tablero al terminar la partida (no se modifica)
     * @param muertas  piedras que los jugadores han marcado como muertas
     * @param komi     compensación para blanco
     * @return la puntuación de cada jugador (la de blanco ya incluye el komi)
     */
    public static Score calcular(Board original, Set<Point> muertas, double komi) {
        Board b = quitarMuertas(original, muertas);

        // 1. Piedras vivas que quedan en el tablero
        int negras = 0;
        int blancas = 0;
        int n = b.getTamano();
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                if (b.get(x, y) == Piedra.NEGRA) {
                    negras++;
                } else if (b.get(x, y) == Piedra.BLANCA) {
                    blancas++;
                }
            }
        }

        // 2. Casillas de territorio de cada uno
        for (Piedra dueno : territorioDe(b).values()) {
            if (dueno == Piedra.NEGRA) {
                negras++;
            } else {
                blancas++;
            }
        }
        return new Score(negras, blancas + komi);
    }

    /**
     * Dueño de cada casilla de territorio, para dibujarlo en el recuento.
     * Las casillas neutrales (que tocan a los dos colores) no aparecen en el mapa.
     *
     * @param original tablero al terminar la partida (no se modifica)
     * @param muertas  piedras marcadas como muertas: su sitio puede pasar a ser territorio
     * @return mapa casilla -> NEGRA o BLANCA (no se puede modificar)
     */
    public static Map<Point, Piedra> territorio(Board original, Set<Point> muertas) {
        return territorioDe(quitarMuertas(original, muertas));
    }

    /** Copia del tablero sin las piedras muertas. Ignora los puntos que caen fuera. */
    private static Board quitarMuertas(Board original, Set<Point> muertas) {
        Board b = original.copia();
        for (Point p : muertas) {
            if (b.dentro(p)) {
                b.set(p, Piedra.VACIA);
            }
        }
        return b;
    }

    /**
     * Recorre cada región de casillas vacías (relleno por inundación) y anota qué colores la rodean.
     * Si la rodea un único color, todas sus casillas son territorio de ese color.
     */
    private static Map<Point, Piedra> territorioDe(Board b) {
        Map<Point, Piedra> resultado = new HashMap<>();
        int n = b.getTamano();
        boolean[][] visitado = new boolean[n][n];

        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                if (b.get(x, y) != Piedra.VACIA || visitado[x][y]) {
                    continue;
                }
                // Casilla vacía nueva: inundamos su región
                Set<Piedra> bordes = EnumSet.noneOf(Piedra.class);
                Set<Point> region = new HashSet<>();
                Deque<Point> pendientes = new ArrayDeque<>();
                pendientes.add(new Point(x, y));
                visitado[x][y] = true;

                while (!pendientes.isEmpty()) {
                    Point actual = pendientes.poll();
                    region.add(actual);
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
                if (bordes.size() == 1) {
                    Piedra dueno = bordes.iterator().next();
                    for (Point p : region) {
                        resultado.put(p, dueno);
                    }
                }
            }
        }
        return Map.copyOf(resultado);
    }
}
