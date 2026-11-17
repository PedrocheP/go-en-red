package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.PartidaHistorial.Resultado;
import es.uclm.go.common.protocol.Protocol;

import java.util.Locale;

/** Textos que muestran igual el cliente y el servidor (historial y repeticiones). */
public final class Textos {

    // Constantes
    /** Lo que se muestra en lugar del nombre de un jugador que ya no está registrado. */
    public static final String ELIMINADO = "(eliminado)";

    // Constructores
    private Textos() {
    }

    // Metodos
    /** @return "Negras" o "Blancas" (o "Nadie" para VACIA) */
    public static String color(Piedra color) {
        return switch (color) {
            case NEGRA -> "Negras";
            case BLANCA -> "Blancas";
            case VACIA -> "Nadie";
        };
    }

    /** @return el nombre, o "(eliminado)" si viene vacío */
    public static String nombre(String nombre) {
        return nombre.isEmpty() ? ELIMINADO : nombre;
    }

    /** @return "puntos", "abandono", "tiempo" o "desconexión" */
    public static String motivo(String motivo) {
        return switch (motivo) {
            case Protocol.MOTIVO_PUNTOS -> "puntos";
            case Protocol.MOTIVO_ABANDONO -> "abandono";
            case Protocol.MOTIVO_TIEMPO -> "tiempo";
            case Protocol.MOTIVO_DESCONEXION -> "desconexión";
            default -> motivo.toLowerCase(Locale.ROOT);
        };
    }

    /** @return "45.5 a 38.0" (negras a blancas) */
    public static String puntos(Score puntos) {
        return Protocol.formatearDecimal(puntos.getNegras()) + " a " + Protocol.formatearDecimal(puntos.getBlancas());
    }

    /**
     * Frase con el resultado de una partida.
     *
     * @param ganador NEGRA, BLANCA o VACIA si fue empate
     * @param nombre  el nombre del ganador (ya preparado con {@link #nombre(String)})
     * @param motivo  uno de los Protocol.MOTIVO_*
     * @param puntos  la puntuación, o null si no terminó por puntos
     * @return por ejemplo "Gana luis por abandono" o "Empate: 40.5 a 40.5"
     */
    public static String resultado(Piedra ganador, String nombre, String motivo, Score puntos) {
        if (ganador == Piedra.VACIA) {
            return puntos == null ? "Empate" : "Empate: " + puntos(puntos);
        }
        String texto = "Gana " + nombre + " (" + color(ganador).toLowerCase(Locale.ROOT) + ") por " + motivo(motivo);
        return puntos == null ? texto : texto + ": " + puntos(puntos);
    }

    /** @return "Ganada", "Perdida" o "Empate" */
    public static String resultado(Resultado resultado) {
        return switch (resultado) {
            case GANADA -> "Ganada";
            case PERDIDA -> "Perdida";
            case EMPATADA -> "Empate";
        };
    }

    /** @return el Elo tras la partida y su cambio, como "1216 (+16)" o "1184 (-16)"; "—" si no se calculó */
    public static String elo(PartidaHistorial p) {
        if (p.getElo().isEmpty()) {
            return "—";
        }
        int cambio = p.getCambioElo().orElseThrow();
        return p.getElo().getAsInt() + " (" + (cambio > 0 ? "+" : "") + cambio + ")";
    }

    /**
     * Lo que marca un reloj de partida. Los segundos se redondean hacia arriba, para que no
     * marque 0:00 mientras quede algo de tiempo.
     *
     * @param ms lo que queda, en milisegundos
     * @return "9:05", o "1:02:30" si queda una hora o más
     */
    public static String reloj(long ms) {
        long segundos = (Math.max(0, ms) + 999) / 1000;
        if (segundos >= 3600) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", segundos / 3600, segundos / 60 % 60, segundos % 60);
        }
        return String.format(Locale.ROOT, "%d:%02d", segundos / 60, segundos % 60);
    }

    /** @return lo que tardó en jugar: "3,2 s" o "1 min 05 s" */
    public static String tiempo(long ms) {
        if (ms < 60_000) {
            return String.format(Locale.forLanguageTag("es"), "%.1f s", ms / 1000.0);
        }
        long segundos = ms / 1000;
        return String.format(Locale.ROOT, "%d min %02d s", segundos / 60, segundos % 60);
    }
}
