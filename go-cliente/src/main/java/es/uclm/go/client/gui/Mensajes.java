package es.uclm.go.client.gui;

import es.uclm.go.common.model.ResultadoJugada.Tipo;

/**
 * Textos en español que se muestran al jugador. Están aquí y no en cada ventana para
 * escribirlos una sola vez: los usan la partida local y el cliente en red (mensaje INVALID).
 */
public final class Mensajes {

    // Constructores
    private Mensajes() { }

    // Metodos
    /**
     * Explicación para el jugador del resultado de una jugada.
     *
     * @param tipo resultado devuelto por GoRules (o recibido del servidor)
     * @return texto listo para mostrar en la interfaz
     */
    public static String motivo(Tipo tipo) {
        return switch (tipo) {
            case OK -> "Jugada correcta";
            case PARTIDA_NO_EN_JUEGO -> "La partida no está en juego";
            case NO_ES_TU_TURNO -> "No es tu turno";
            case FUERA_DEL_TABLERO -> "Esa posición está fuera del tablero";
            case CASILLA_OCUPADA -> "Esa intersección ya está ocupada";
            case SUICIDIO -> "Jugada prohibida: tu grupo se quedaría sin libertades (suicidio)";
            case KO -> "Jugada prohibida por ko: repetiría una posición anterior";
        };
    }
}
