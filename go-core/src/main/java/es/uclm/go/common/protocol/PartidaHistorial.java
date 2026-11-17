package es.uclm.go.common.protocol;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Una fila del historial de un jugador: una partida terminada vista desde su lado
 * (con qué color jugó, contra quién y si ganó). Es inmutable. Viaja en el mensaje HISTORY
 * como un elemento de la lista:
 * id,fecha,tamaño,color,rival,ganador,motivo,puntosN,puntosB,movimientos,elo,cambioElo
 * (elo y cambioElo vacíos si en esa partida no se calculó el Elo).
 */
public final class PartidaHistorial {

    /** Cómo le fue al jugador del historial. */
    public enum Resultado {
        GANADA, PERDIDA, EMPATADA
    }

    // Constantes
    private static final int NUMERO_DATOS = 12;

    // Atributos
    private final int id;
    private final LocalDateTime fecha;
    private final int tamano;
    private final Piedra miColor;
    private final String rival;       // "" si el rival ya no está registrado
    private final Piedra ganador;
    private final String motivo;
    private final Score puntos;       // null si no terminó por puntos
    private final int movimientos;
    private final Integer elo;        // null si en esta partida no se calculó el Elo
    private final Integer cambioElo;  // null igual que elo

    // Constructores
    /**
     * @param id          el número de la partida en la BBDD (para pedir su repetición)
     * @param fecha       cuándo terminó
     * @param tamano      9, 13 o 19
     * @param miColor     el color con el que jugó el dueño del historial (NEGRA o BLANCA)
     * @param rival       el nombre del rival, o "" si ya no está registrado
     * @param ganador     NEGRA, BLANCA o VACIA si fue empate
     * @param motivo      uno de los Protocol.MOTIVO_*
     * @param puntos      la puntuación si terminó por PUNTOS; null en cualquier otro caso
     * @param movimientos cuántos movimientos tuvo (jugadas, pases y abandono)
     * @param elo         el Elo del dueño del historial después de la partida; null si no se calculó
     * @param cambioElo   cuánto cambió ese Elo (+16, -12...); null si no se calculó
     * @throws IllegalArgumentException si falta algún dato o no es válido
     */
    public PartidaHistorial(int id, LocalDateTime fecha, int tamano, Piedra miColor, String rival,
                            Piedra ganador, String motivo, Score puntos, int movimientos,
                            Integer elo, Integer cambioElo) {
        if (fecha == null || rival == null || ganador == null || motivo == null) {
            throw new IllegalArgumentException("Faltan datos de la partida del historial.");
        }
        if (miColor != Piedra.NEGRA && miColor != Piedra.BLANCA) {
            throw new IllegalArgumentException("El color debe ser NEGRA o BLANCA.");
        }
        if (movimientos < 0) {
            throw new IllegalArgumentException("El número de movimientos no puede ser negativo.");
        }
        if ((elo == null) != (cambioElo == null)) {
            throw new IllegalArgumentException("El Elo y su cambio van juntos: los dos o ninguno.");
        }
        this.id = id;
        this.fecha = fecha.truncatedTo(ChronoUnit.SECONDS);
        this.tamano = tamano;
        this.miColor = miColor;
        this.rival = rival;
        this.ganador = ganador;
        this.motivo = motivo;
        this.puntos = puntos;
        this.movimientos = movimientos;
        this.elo = elo;
        this.cambioElo = cambioElo;
    }

    // Metodos
    /** @return los datos como elemento de una lista del protocolo (ver Protocol.unirLista) */
    public List<String> aElemento() {
        return List.of(String.valueOf(id), fecha.toString(), String.valueOf(tamano), miColor.name(), rival,
                ganador.name(), motivo,
                puntos == null ? "" : Protocol.formatearDecimal(puntos.getNegras()),
                puntos == null ? "" : Protocol.formatearDecimal(puntos.getBlancas()),
                String.valueOf(movimientos),
                elo == null ? "" : String.valueOf(elo),
                cambioElo == null ? "" : String.valueOf(cambioElo));
    }

    /**
     * Lee una fila a partir de un elemento de la lista del mensaje HISTORY.
     *
     * @throws IllegalArgumentException si al elemento le faltan datos o tienen mal formato
     */
    public static PartidaHistorial desdeElemento(List<String> datos) {
        if (datos.size() != NUMERO_DATOS) {
            throw new IllegalArgumentException("Una partida del historial tiene " + NUMERO_DATOS
                    + " datos, no " + datos.size() + ".");
        }
        Score puntos = datos.get(7).isEmpty() ? null
                : new Score(Double.parseDouble(datos.get(7)), Double.parseDouble(datos.get(8)));
        Integer elo = datos.get(10).isEmpty() ? null : Integer.valueOf(datos.get(10));
        Integer cambio = datos.get(11).isEmpty() ? null : Integer.valueOf(datos.get(11));
        return new PartidaHistorial(Integer.parseInt(datos.get(0)), leerFecha(datos.get(1)),
                Integer.parseInt(datos.get(2)), Piedra.valueOf(datos.get(3)), datos.get(4),
                Piedra.valueOf(datos.get(5)), datos.get(6), puntos, Integer.parseInt(datos.get(9)), elo, cambio);
    }

    /**
     * Lee una fecha escrita con LocalDateTime.toString(), por ejemplo "2026-11-02T15:48:49".
     *
     * @throws IllegalArgumentException si no es una fecha válida
     */
    static LocalDateTime leerFecha(String texto) {
        try {
            return LocalDateTime.parse(texto);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Fecha no válida: " + texto, e);
        }
    }

    @Override
    public String toString() {
        return "#" + id + " " + fecha + " " + miColor + " contra " + (rival.isEmpty() ? "(eliminado)" : rival)
                + ": " + getResultado() + " por " + motivo;
    }

    // Getters
    public int getId() {
        return id;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public int getTamano() {
        return tamano;
    }

    public Piedra getMiColor() {
        return miColor;
    }

    /** @return el nombre del rival, o "" si ya no está registrado */
    public String getRival() {
        return rival;
    }

    public Piedra getGanador() {
        return ganador;
    }

    /** @return GANADA, PERDIDA o EMPATADA, desde el punto de vista del dueño del historial */
    public Resultado getResultado() {
        if (ganador == Piedra.VACIA) {
            return Resultado.EMPATADA;
        }
        return ganador == miColor ? Resultado.GANADA : Resultado.PERDIDA;
    }

    public String getMotivo() {
        return motivo;
    }

    /** @return la puntuación si terminó por PUNTOS, o vacío si no */
    public Optional<Score> getPuntos() {
        return Optional.ofNullable(puntos);
    }

    public int getMovimientos() {
        return movimientos;
    }

    /** @return el Elo del dueño del historial después de la partida, o vacío si no se calculó */
    public OptionalInt getElo() {
        return elo == null ? OptionalInt.empty() : OptionalInt.of(elo);
    }

    /** @return cuánto cambió su Elo en esta partida (+16, -12...), o vacío si no se calculó */
    public OptionalInt getCambioElo() {
        return cambioElo == null ? OptionalInt.empty() : OptionalInt.of(cambioElo);
    }
}
