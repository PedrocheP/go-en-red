package es.uclm.go.server.datos;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Protocol;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Todo lo que se guarda de una partida al terminar: jugadores, resultado, configuración,
 * fechas y movimientos. Es inmutable. GameSession la crea y se la pasa al repositorio.
 */
public final class PartidaTerminada {

    // Constantes
    private static final Set<String> MOTIVOS = Set.of(Protocol.MOTIVO_PUNTOS, Protocol.MOTIVO_ABANDONO,
            Protocol.MOTIVO_TIEMPO, Protocol.MOTIVO_DESCONEXION);

    // Atributos
    private final String negras;
    private final String blancas;
    private final Piedra ganador;
    private final String motivo;
    private final int tamano;
    private final double komi;
    private final Score puntos;       // null si no terminó por puntos
    private final LocalDateTime inicio;
    private final LocalDateTime fin;
    private final List<Movimiento> movimientos;
    private final ControlTiempo tiempo;
    private final int handicap;

    // Constructores
    /**
     * Una partida jugada sin límite de tiempo. Los parámetros son los del otro constructor.
     */
    public PartidaTerminada(String negras, String blancas, Piedra ganador, String motivo, int tamano,
                            double komi, Score puntos, LocalDateTime inicio, LocalDateTime fin,
                            List<Movimiento> movimientos) {
        this(negras, blancas, ganador, motivo, tamano, komi, puntos, inicio, fin, movimientos,
                ControlTiempo.SIN_LIMITE);
    }

    /**
     * Crea el registro de una partida terminada.
     *
     * @param negras      nombre de quien jugó con negras
     * @param blancas     nombre de quien jugó con blancas
     * @param ganador     NEGRA, BLANCA o VACIA si es empate
     * @param motivo      uno de los Protocol.MOTIVO_*
     * @param tamano      9, 13 o 19
     * @param komi        el komi de la partida
     * @param puntos      la puntuación si terminó por PUNTOS; null en cualquier otro caso
     * @param inicio      cuándo llegó el rival y empezó la partida
     * @param fin         cuándo terminó
     * @param movimientos las acciones en orden (se guarda una copia)
     * @param tiempo      el tiempo con el que se jugó
     * @throws IllegalArgumentException si falta algún dato o no son coherentes entre sí
     */
    public PartidaTerminada(String negras, String blancas, Piedra ganador, String motivo, int tamano,
                            double komi, Score puntos, LocalDateTime inicio, LocalDateTime fin,
                            List<Movimiento> movimientos, ControlTiempo tiempo) {
        this(negras, blancas, ganador, motivo, tamano, komi, puntos, inicio, fin, movimientos, tiempo, 0);
    }

    /**
     * Igual que el anterior, para una partida con hándicap.
     *
     * @param handicap las piedras de ventaja con las que empezaron las negras (0 = ninguna)
     * @throws IllegalArgumentException si falta algún dato o no son coherentes entre sí
     */
    public PartidaTerminada(String negras, String blancas, Piedra ganador, String motivo, int tamano,
                            double komi, Score puntos, LocalDateTime inicio, LocalDateTime fin,
                            List<Movimiento> movimientos, ControlTiempo tiempo, int handicap) {
        if (!es.uclm.go.common.model.Handicap.esValido(handicap)) {
            throw new IllegalArgumentException("Hándicap no válido: " + handicap);
        }
        if (negras == null || blancas == null || ganador == null || motivo == null
                || inicio == null || fin == null || movimientos == null || tiempo == null) {
            throw new IllegalArgumentException("Faltan datos de la partida (solo puntos puede ser null).");
        }
        if (!MOTIVOS.contains(motivo)) {
            throw new IllegalArgumentException("Motivo de fin desconocido: " + motivo);
        }
        if (tamano != 9 && tamano != 13 && tamano != 19) {
            throw new IllegalArgumentException("El tablero debe ser de 9, 13 o 19.");
        }
        boolean porPuntos = motivo.equals(Protocol.MOTIVO_PUNTOS);
        if (porPuntos != (puntos != null)) {
            throw new IllegalArgumentException("Hay puntos si y solo si la partida terminó por PUNTOS.");
        }
        if (puntos != null && puntos.getGanador() != ganador) {
            throw new IllegalArgumentException("El ganador no coincide con los puntos.");
        }
        if (ganador == Piedra.VACIA && !porPuntos) {
            throw new IllegalArgumentException("Solo se puede empatar en el recuento.");
        }
        if (fin.isBefore(inicio)) {
            throw new IllegalArgumentException("La partida no puede terminar antes de empezar.");
        }
        this.negras = negras;
        this.blancas = blancas;
        this.ganador = ganador;
        this.motivo = motivo;
        this.tamano = tamano;
        this.komi = komi;
        this.puntos = puntos;
        this.inicio = inicio;
        this.fin = fin;
        this.movimientos = List.copyOf(movimientos);
        this.tiempo = tiempo;
        this.handicap = handicap;
    }

    // Metodos
    @Override
    public String toString() {
        return negras + " vs " + blancas + ": gana " + ganador + " por " + motivo
                + " (" + tamano + "x" + tamano + ", " + movimientos.size() + " movimientos)";
    }

    // Getters
    public String getNegras() {
        return negras;
    }

    public String getBlancas() {
        return blancas;
    }

    /** @return NEGRA, BLANCA o VACIA si es empate */
    public Piedra getGanador() {
        return ganador;
    }

    /** @return PUNTOS, ABANDONO, TIEMPO o DESCONEXION */
    public String getMotivo() {
        return motivo;
    }

    public int getTamano() {
        return tamano;
    }

    public double getKomi() {
        return komi;
    }

    /** @return la puntuación si terminó por PUNTOS, o vacío si no */
    public Optional<Score> getPuntos() {
        return Optional.ofNullable(puntos);
    }

    public LocalDateTime getInicio() {
        return inicio;
    }

    public LocalDateTime getFin() {
        return fin;
    }

    /** @return los movimientos en orden (la lista no se puede modificar) */
    public List<Movimiento> getMovimientos() {
        return movimientos;
    }

    /** @return el tiempo con el que se jugó (ControlTiempo.SIN_LIMITE si no había límite) */
    public ControlTiempo getTiempo() {
        return tiempo;
    }

    /** @return las piedras de ventaja con las que empezaron las negras (0 si no hubo hándicap) */
    public int getHandicap() {
        return handicap;
    }
}
