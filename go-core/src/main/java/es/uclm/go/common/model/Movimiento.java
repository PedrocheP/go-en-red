package es.uclm.go.common.model;

import java.util.Optional;

/**
 * Una acción de una partida: colocar una piedra, pasar o abandonar. El servidor las guarda
 * en la BBDD (tabla movimiento) y con ellas se repiten las partidas. Es inmutable y se crea
 * con {@link #colocar}, {@link #pase} o {@link #abandono}.
 */
public final class Movimiento {

    /** Qué hizo el jugador (los mismos valores que el ENUM de la tabla). */
    public enum Tipo {
        /** Colocó una piedra. */
        JUGADA,
        /** Pasó. */
        PASE,
        /** Abandonó o se desconectó. */
        ABANDONO
    }

    // Atributos
    private final int numero;
    private final Piedra color;
    private final Tipo tipo;
    private final Point casilla;      // null en pases y abandonos
    private final int capturas;
    private final long tiempoMs;

    // Constructores
    private Movimiento(int numero, Piedra color, Tipo tipo, Point casilla, int capturas, long tiempoMs) {
        if (numero < 1) {
            throw new IllegalArgumentException("El número de movimiento empieza en 1.");
        }
        if (color != Piedra.NEGRA && color != Piedra.BLANCA) {
            throw new IllegalArgumentException("El color debe ser NEGRA o BLANCA.");
        }
        if (capturas < 0 || tiempoMs < 0) {
            throw new IllegalArgumentException("Las capturas y el tiempo no pueden ser negativos.");
        }
        this.numero = numero;
        this.color = color;
        this.tipo = tipo;
        this.casilla = casilla;
        this.capturas = capturas;
        this.tiempoMs = tiempoMs;
    }

    // Metodos
    /**
     * Un jugador coloca una piedra.
     *
     * @param numero   posición en la partida (1, 2, 3...)
     * @param color    quién juega
     * @param casilla  dónde coloca
     * @param capturas piedras rivales que captura con ella
     * @param tiempoMs lo que ha tardado en jugar
     * @throws IllegalArgumentException si algún dato no es válido
     */
    public static Movimiento colocar(int numero, Piedra color, Point casilla, int capturas, long tiempoMs) {
        if (casilla == null) {
            throw new IllegalArgumentException("Una jugada necesita una casilla.");
        }
        return new Movimiento(numero, color, Tipo.JUGADA, casilla, capturas, tiempoMs);
    }

    /** Un jugador pasa. Mismos parámetros que {@link #colocar}, sin casilla ni capturas. */
    public static Movimiento pase(int numero, Piedra color, long tiempoMs) {
        return new Movimiento(numero, color, Tipo.PASE, null, 0, tiempoMs);
    }

    /** Un jugador abandona o se desconecta. Mismos parámetros que {@link #pase}. */
    public static Movimiento abandono(int numero, Piedra color, long tiempoMs) {
        return new Movimiento(numero, color, Tipo.ABANDONO, null, 0, tiempoMs);
    }

    @Override
    public String toString() {
        String donde = casilla == null ? "" : " " + casilla;
        return numero + ". " + color + " " + tipo + donde + " (" + capturas + " capt., " + tiempoMs + " ms)";
    }

    // Getters
    public int getNumero() {
        return numero;
    }

    public Piedra getColor() {
        return color;
    }

    public Tipo getTipo() {
        return tipo;
    }

    /** @return la casilla de una JUGADA, o vacío en pases y abandonos */
    public Optional<Point> getCasilla() {
        return Optional.ofNullable(casilla);
    }

    public int getCapturas() {
        return capturas;
    }

    public long getTiempoMs() {
        return tiempoMs;
    }
}
