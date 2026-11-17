package es.uclm.go.common.protocol;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Protocol.Comando;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Una partida terminada con todos sus movimientos, para verla de nuevo jugada a jugada.
 * Es inmutable. Viaja en el mensaje
 * REPLAY|id|fecha|tamaño|komi|negras|blancas|ganador|motivo|puntosN|puntosB|movimientos,
 * donde cada movimiento es "color,tipo,x,y,capturas,tiempoMs" (x e y vacíos si no es una JUGADA).
 */
public final class Repeticion {

    // Constantes
    private static final int NUMERO_CAMPOS = 11;
    private static final int NUMERO_DATOS_MOVIMIENTO = 6;

    // Atributos
    private final int id;
    private final LocalDateTime fecha;
    private final int tamano;
    private final double komi;
    private final String negras;      // "" si ya no está registrado
    private final String blancas;     // "" si ya no está registrado
    private final Piedra ganador;
    private final String motivo;
    private final Score puntos;       // null si no terminó por puntos
    private final List<Movimiento> movimientos;
    private final int handicap;

    // Constructores
    /**
     * @param id          el número de la partida en la BBDD
     * @param fecha       cuándo terminó
     * @param tamano      9, 13 o 19
     * @param komi        el komi de la partida
     * @param negras      quién jugó con negras, o "" si ya no está registrado
     * @param blancas     quién jugó con blancas, o "" si ya no está registrado
     * @param ganador     NEGRA, BLANCA o VACIA si fue empate
     * @param motivo      uno de los Protocol.MOTIVO_*
     * @param puntos      la puntuación si terminó por PUNTOS; null en cualquier otro caso
     * @param movimientos los movimientos en orden (se guarda una copia)
     * @throws IllegalArgumentException si falta algún dato o no es válido
     */
    public Repeticion(int id, LocalDateTime fecha, int tamano, double komi, String negras, String blancas,
                      Piedra ganador, String motivo, Score puntos, List<Movimiento> movimientos) {
        this(id, fecha, tamano, komi, negras, blancas, ganador, motivo, puntos, movimientos, 0);
    }

    /**
     * Igual que el anterior, para una partida con hándicap.
     *
     * @param handicap las piedras de ventaja con las que empezaron las negras (0 = ninguna)
     */
    public Repeticion(int id, LocalDateTime fecha, int tamano, double komi, String negras, String blancas,
                      Piedra ganador, String motivo, Score puntos, List<Movimiento> movimientos, int handicap) {
        if (fecha == null || negras == null || blancas == null || ganador == null || motivo == null
                || movimientos == null) {
            throw new IllegalArgumentException("Faltan datos de la repetición.");
        }
        if (tamano != 9 && tamano != 13 && tamano != 19) {
            throw new IllegalArgumentException("El tablero debe ser de 9, 13 o 19.");
        }
        this.id = id;
        this.fecha = fecha.truncatedTo(ChronoUnit.SECONDS);
        this.tamano = tamano;
        this.komi = komi;
        this.negras = negras;
        this.blancas = blancas;
        this.ganador = ganador;
        this.motivo = motivo;
        this.puntos = puntos;
        this.movimientos = List.copyOf(movimientos);
        this.handicap = handicap;
    }

    // Metodos
    /** @return el mensaje REPLAY con todos los datos */
    public Mensaje aMensaje() {
        List<List<String>> lista = new ArrayList<>();
        for (Movimiento m : movimientos) {
            Optional<Point> casilla = m.getCasilla();
            lista.add(List.of(m.getColor().name(), m.getTipo().name(),
                    casilla.map(p -> String.valueOf(p.getX())).orElse(""),
                    casilla.map(p -> String.valueOf(p.getY())).orElse(""),
                    String.valueOf(m.getCapturas()), String.valueOf(m.getTiempoMs())));
        }
        return new Mensaje(Comando.REPLAY, String.valueOf(id), fecha.toString(), String.valueOf(tamano),
                Protocol.formatearDecimal(komi), negras, blancas, ganador.name(), motivo,
                puntos == null ? "" : Protocol.formatearDecimal(puntos.getNegras()),
                puntos == null ? "" : Protocol.formatearDecimal(puntos.getBlancas()),
                Protocol.unirLista(lista), String.valueOf(handicap));
    }

    /**
     * Lee una repetición a partir de un mensaje REPLAY.
     *
     * @throws IllegalArgumentException si no es un REPLAY o le faltan datos o tienen mal formato
     */
    public static Repeticion desdeMensaje(Mensaje m) {
        // El hándicap es el último campo y se añadió después: un REPLAY sin él es una partida sin ventaja
        if (m.getComando() != Comando.REPLAY
                || (m.getNumeroCampos() != NUMERO_CAMPOS && m.getNumeroCampos() != NUMERO_CAMPOS + 1)) {
            throw new IllegalArgumentException("Se esperaba un REPLAY con " + NUMERO_CAMPOS + " campos: " + m);
        }
        int handicap = m.getNumeroCampos() > NUMERO_CAMPOS ? m.getEntero(NUMERO_CAMPOS) : 0;
        Score puntos = m.getCampo(8).isEmpty() ? null : new Score(m.getDecimal(8), m.getDecimal(9));
        List<Movimiento> movimientos = new ArrayList<>();
        for (List<String> datos : m.getLista(10)) {
            movimientos.add(leerMovimiento(movimientos.size() + 1, datos));
        }
        return new Repeticion(m.getEntero(0), PartidaHistorial.leerFecha(m.getCampo(1)), m.getEntero(2),
                m.getDecimal(3), m.getCampo(4), m.getCampo(5), Piedra.valueOf(m.getCampo(6)), m.getCampo(7),
                puntos, movimientos, handicap);
    }

    /** Lee un movimiento "color,tipo,x,y,capturas,tiempoMs". */
    private static Movimiento leerMovimiento(int numero, List<String> datos) {
        if (datos.size() != NUMERO_DATOS_MOVIMIENTO) {
            throw new IllegalArgumentException("Un movimiento tiene " + NUMERO_DATOS_MOVIMIENTO
                    + " datos, no " + datos.size() + ".");
        }
        Piedra color = Piedra.valueOf(datos.get(0));
        Movimiento.Tipo tipo = Movimiento.Tipo.valueOf(datos.get(1));
        long tiempo = Long.parseLong(datos.get(5));
        return switch (tipo) {
            case JUGADA -> Movimiento.colocar(numero, color,
                    new Point(Integer.parseInt(datos.get(2)), Integer.parseInt(datos.get(3))),
                    Integer.parseInt(datos.get(4)), tiempo);
            case PASE -> Movimiento.pase(numero, color, tiempo);
            case ABANDONO -> Movimiento.abandono(numero, color, tiempo);
        };
    }

    @Override
    public String toString() {
        return "Repetición #" + id + ": " + negras + " vs " + blancas + " (" + movimientos.size() + " movimientos)";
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

    public double getKomi() {
        return komi;
    }

    /** @return quién jugó con negras, o "" si ya no está registrado */
    public String getNegras() {
        return negras;
    }

    /** @return quién jugó con blancas, o "" si ya no está registrado */
    public String getBlancas() {
        return blancas;
    }

    /** @return NEGRA, BLANCA o VACIA si fue empate */
    public Piedra getGanador() {
        return ganador;
    }

    public String getMotivo() {
        return motivo;
    }

    /** @return la puntuación si terminó por PUNTOS, o vacío si no */
    public Optional<Score> getPuntos() {
        return Optional.ofNullable(puntos);
    }

    /** @return las piedras de ventaja con las que empezaron las negras (0 si no hubo hándicap) */
    public int getHandicap() {
        return handicap;
    }

    /** @return los movimientos en orden (la lista no se puede modificar) */
    public List<Movimiento> getMovimientos() {
        return movimientos;
    }
}
