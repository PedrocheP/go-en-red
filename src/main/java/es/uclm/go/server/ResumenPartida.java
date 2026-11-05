package es.uclm.go.server;

import es.uclm.go.common.model.Piedra;

/**
 * "Foto" de una partida en un momento dado, para mostrarla en la ventana del servidor.
 * Es inmutable: la Sala la prepara dentro de su cerrojo y la ventana la puede leer
 * después desde otro hilo sin peligro.
 */
public final class ResumenPartida {

    // Atributos
    private final int id;
    private final String negras;
    private final String blancas;
    private final int tamano;
    private final int jugada;
    private final String estado;
    private final Piedra turno;

    // Constructores
    /**
     * @param id      el número de la partida
     * @param negras  quien juega con negras ("" si aún no hay)
     * @param blancas quien juega con blancas ("" si aún no hay)
     * @param tamano  9, 13 o 19
     * @param jugada  número de jugadas hechas (0 si no ha empezado)
     * @param estado  ESPERANDO, JUGANDO o RECUENTO
     * @param turno   a quién le toca
     */
    public ResumenPartida(int id, String negras, String blancas, int tamano, int jugada, String estado,
                          Piedra turno) {
        this.id = id;
        this.negras = negras;
        this.blancas = blancas;
        this.tamano = tamano;
        this.jugada = jugada;
        this.estado = estado;
        this.turno = turno;
    }

    // Metodos
    /** Crea la foto de una partida. Hay que llamarlo dentro del cerrojo de la Sala. */
    static ResumenPartida de(GameSession g) {
        return new ResumenPartida(g.getId(), g.getNombreNegras(), g.getNombreBlancas(), g.getTamano(),
                g.getEstado().getNumeroJugada(), g.getEstadoTexto(), g.getEstado().getTurno());
    }

    // Getters
    public int getId() {
        return id;
    }

    public String getNegras() {
        return negras;
    }

    public String getBlancas() {
        return blancas;
    }

    public int getTamano() {
        return tamano;
    }

    public int getJugada() {
        return jugada;
    }

    public String getEstado() {
        return estado;
    }

    public Piedra getTurno() {
        return turno;
    }
}