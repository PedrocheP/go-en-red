package es.uclm.go.common.model;

import java.util.List;

/**
 * Resultado de intentar una acción. Si es válida (tipo OK), incluye las piedras capturadas;
 * si no, indica el motivo del rechazo. Estos motivos serán los errores del protocolo de red.
 */

public final class ResultadoJugada {

    /** Posibles resultados de una acción. */
    public enum Tipo {
        OK,
        PARTIDA_NO_EN_JUEGO,
        NO_ES_TU_TURNO,
        FUERA_DEL_TABLERO,
        CASILLA_OCUPADA,
        SUICIDIO,
        KO
    }

    // Atributos
    private final Tipo tipo;
    private final List<Point> capturadas;

    // Constructores
    private ResultadoJugada(Tipo tipo, List<Point> capturadas) {
        this.tipo = tipo;
        this.capturadas = List.copyOf(capturadas);
    }

    // Metodos
    /** Acción válida, con las piedras que ha capturado (lista vacía si no capturó nada). */
    static ResultadoJugada ok(List<Point> capturadas) {
        return new ResultadoJugada(Tipo.OK, capturadas);
    }

    /** Acción rechazada por el motivo indicado. */
    static ResultadoJugada error(Tipo motivo) {
        return new ResultadoJugada(motivo, List.of());
    }

    public boolean esValida() {
        return tipo == Tipo.OK;
    }

    @Override
    public String toString() {
        return "ResultadoJugada[" + tipo + ", capturadas=" + capturadas + "]";
    }

    // Getters
    public Tipo getTipo() {
        return tipo;
    }

    public List<Point> getCapturadas() {
        return capturadas;
    }
}
