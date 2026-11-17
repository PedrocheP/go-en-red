package es.uclm.go.common.model;

/** Una intersección del tablero: columna x y fila y, empezando en 0. */
public final class Point {

    // Atributos
    private final int x;
    private final int y;

    // Constructores
    public Point(int x, int y) {
        this.x = x;
        this.y = y;
    }

    // Metodos
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Point otro)) {
            return false;
        }
        return x == otro.x && y == otro.y;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(x, y);
    }

    @Override
    public String toString() {
        return "Point[x=" + x + ", y=" + y + "]";
    }

    // Getters
    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }
}



