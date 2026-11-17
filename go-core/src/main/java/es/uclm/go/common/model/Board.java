package es.uclm.go.common.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tablero de Go. Solo sabe qué hay en cada casilla y calcular grupos y libertades;
 * las reglas (capturas, suicidio, ko, turnos) están en GoRules.
 */

public final class Board {

    // Atributos
    private final int tamano;
    private final Piedra[][] casillas;
    private long hash;

    // Constructores
    public Board(int tamano) {
        if (tamano < 2 || tamano > Zobrist.MAX_TAMANO) {
            throw new IllegalArgumentException("Tamaño de tablero no válido: " + tamano);
        }
        this.tamano = tamano;
        this.casillas = new Piedra[tamano][tamano];
        for (Piedra[] columna : casillas) {
            Arrays.fill(columna, Piedra.VACIA);
        }
        this.hash = 0L;
    }

    /** Constructor de copia (copia profunda). Solo lo usa copia(). */
    private Board(Board otro) {
        this.tamano = otro.tamano;
        this.casillas = new Piedra[tamano][];
        for (int x = 0; x < tamano; x++) {
            this.casillas[x] = otro.casillas[x].clone();
        }
        this.hash = otro.hash;
    }

    // Metodos
    /** Devuelve un tablero nuevo e independiente, para probar jugadas sin tocar el real. */
    public Board copia() {
        return new Board(this);
    }

    /** true si el punto está dentro del tablero. */
    public boolean dentro(Point p) {
        return p.getX() >= 0 && p.getX() < tamano && p.getY() >= 0 && p.getY() < tamano;
    }

    public Piedra get(Point p) {
        return casillas[p.getX()][p.getY()];
    }

    public Piedra get(int x, int y) {
        return casillas[x][y];
    }

    /**
     * Coloca (o quita, con VACIA) una piedra y actualiza el hash.
     * Es package-private: solo GoRules y ScoreCalculator pueden modificar el tablero.
     */
    void set(Point p, Piedra nueva) {
        Piedra anterior = casillas[p.getX()][p.getY()];
        if (anterior != Piedra.VACIA) {
            hash ^= Zobrist.valor(p.getX(), p.getY(), anterior);
        }
        if (nueva != Piedra.VACIA) {
            hash ^= Zobrist.valor(p.getX(), p.getY(), nueva);
        }
        casillas[p.getX()][p.getY()] = nueva;
    }

    /** Casillas adyacentes: 2 en las esquinas, 3 en los bordes, 4 en el centro. */
    public List<Point> vecinos(Point p) {
        List<Point> v = new ArrayList<>(4);
        int x = p.getX();
        int y = p.getY();
        if (x > 0) {
            v.add(new Point(x - 1, y));
        }
        if (x < tamano - 1) {
            v.add(new Point(x + 1, y));
        }
        if (y > 0) {
            v.add(new Point(x, y - 1));
        }
        if (y < tamano - 1) {
            v.add(new Point(x, y + 1));
        }
        return v;
    }

    /** Recorrido en anchura (BFS) desde una piedra: devuelve su grupo y sus libertades. */
    public Group grupo(Point inicio) {
        Piedra color = get(inicio);
        if (color == Piedra.VACIA) {
            throw new IllegalArgumentException("No hay ninguna piedra en " + inicio);
        }
        Set<Point> piedras = new HashSet<>();
        Set<Point> libertades = new HashSet<>();
        Deque<Point> pendientes = new ArrayDeque<>();
        piedras.add(inicio);
        pendientes.add(inicio);

        while (!pendientes.isEmpty()) {
            Point actual = pendientes.poll();
            for (Point v : vecinos(actual)) {
                Piedra c = get(v);
                if (c == Piedra.VACIA) {
                    libertades.add(v);
                } else if (c == color && piedras.add(v)) {
                    pendientes.add(v);
                }
            }
        }
        return new Group(color, piedras, libertades);
    }

    /** Texto para depurar: X = negra, O = blanca, . = vacía. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < tamano; y++) {
            for (int x = 0; x < tamano; x++) {
                sb.append(switch (casillas[x][y]) {
                    case NEGRA -> 'X';
                    case BLANCA -> 'O';
                    case VACIA -> '.';
                });
                if (x < tamano - 1) {
                    sb.append(' ');
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    // Getters
    public int getTamano() {
        return tamano;
    }

    public long getHash() {
        return hash;
    }

}
