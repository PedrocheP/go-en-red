package es.uclm.go.common.model;

import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.ResultadoJugada.Tipo;

import java.util.List;

/**
 * Reconstruye una partida guardada movimiento a movimiento, aplicando las reglas de GoRules
 * sobre un GameState nuevo. Así la repetición usa exactamente las mismas reglas que la partida.
 * <p>
 * Los movimientos guardados no incluyen el "reanudar" del recuento: si después de dos pases
 * llega otra jugada o pase, es que los jugadores reanudaron, y aquí se reanuda también.
 */
public final class ReproductorPartida {

    // Atributos
    private final int tamano;
    private final double komi;
    private final int handicap;
    private final List<Movimiento> movimientos;

    // Constructores
    /**
     * Comprueba que todos los movimientos son legales en ese orden.
     *
     * @param tamano      9, 13 o 19
     * @param komi        el komi de la partida
     * @param movimientos los movimientos en orden (se guarda una copia)
     * @throws IllegalArgumentException si algún movimiento no se puede aplicar (datos dañados)
     */
    public ReproductorPartida(int tamano, double komi, List<Movimiento> movimientos) {
        this(tamano, komi, 0, movimientos);
    }

    /**
     * Igual que el anterior, para una partida con hándicap.
     *
     * @param handicap las piedras de ventaja con las que empezaron las negras (0 = ninguna)
     */
    public ReproductorPartida(int tamano, double komi, int handicap, List<Movimiento> movimientos) {
        this.tamano = tamano;
        this.komi = komi;
        this.handicap = handicap;
        this.movimientos = List.copyOf(movimientos);
        estadoEn(this.movimientos.size());   // si alguno falla, lanza la excepción aquí
    }

    // Metodos
    /**
     * La partida tal como estaba después de aplicar los n primeros movimientos.
     * Cada llamada crea un GameState nuevo, así que se puede modificar sin miedo.
     *
     * @param n de 0 (tablero vacío) a getTotal() (posición final)
     * @return el estado tras n movimientos
     * @throws IllegalArgumentException si n está fuera de ese rango
     */
    public GameState estadoEn(int n) {
        if (n < 0 || n > movimientos.size()) {
            throw new IllegalArgumentException("Movimiento fuera de rango: " + n);
        }
        GameState estado = new GameState(tamano, komi, handicap);
        for (int i = 0; i < n; i++) {
            aplicar(estado, movimientos.get(i));
        }
        return estado;
    }

    /** Aplica un movimiento con GoRules; si no es legal, lanza IllegalArgumentException. */
    private static void aplicar(GameState estado, Movimiento m) {
        if (m.getTipo() != Movimiento.Tipo.ABANDONO && estado.getFase() == Fase.RECUENTO) {
            GoRules.reanudar(estado);   // tras dos pases se siguió jugando: hubo un "reanudar"
        }
        ResultadoJugada r = switch (m.getTipo()) {
            case JUGADA -> GoRules.jugar(estado, m.getColor(), m.getCasilla().orElseThrow());
            case PASE -> GoRules.pasar(estado, m.getColor());
            case ABANDONO -> GoRules.abandonar(estado, m.getColor());
        };
        if (r.getTipo() != Tipo.OK) {
            throw new IllegalArgumentException("El movimiento " + m + " no se puede aplicar: " + r.getTipo());
        }
    }

    // Getters
    /** @return cuántos movimientos tiene la partida */
    public int getTotal() {
        return movimientos.size();
    }

    /**
     * @param n de 1 a getTotal()
     * @return el movimiento número n (el primero es el 1)
     */
    public Movimiento getMovimiento(int n) {
        return movimientos.get(n - 1);
    }

    public int getTamano() {
        return tamano;
    }
}
