package es.uclm.go.server.datos;

/**
 * Estadísticas de un jugador registrado. Es inmutable: para actualizarlas se crea
 * un objeto nuevo con {@link #conVictoria()}, {@link #conDerrota()} o {@link #conEmpate()}.
 */
public final class Estadisticas {

    // Constantes
    /** Elo con el que empieza todo jugador nuevo. */
    public static final int ELO_INICIAL = 1200;

    // Atributos
    private final String nombre;
    private final int ganadas;
    private final int perdidas;
    private final int empatadas;
    private final int elo;

    // Constructores
    /**
     * Crea las estadísticas de un jugador.
     *
     * @param nombre    el nombre del jugador
     * @param ganadas   partidas ganadas
     * @param perdidas  partidas perdidas
     * @param empatadas partidas empatadas
     * @param elo       puntuación Elo
     * @throws IllegalArgumentException si algún contador es negativo
     */
    public Estadisticas(String nombre, int ganadas, int perdidas, int empatadas, int elo) {
        if (ganadas < 0 || perdidas < 0 || empatadas < 0) {
            throw new IllegalArgumentException("Los contadores de partidas no pueden ser negativos.");
        }
        this.nombre = nombre;
        this.ganadas = ganadas;
        this.perdidas = perdidas;
        this.empatadas = empatadas;
        this.elo = elo;
    }

    // Metodos
    /** Estadísticas de un jugador recién registrado: sin partidas y con el Elo inicial. */
    public static Estadisticas nuevas(String nombre) {
        return new Estadisticas(nombre, 0, 0, 0, ELO_INICIAL);
    }

    /** @return una copia con una partida ganada más */
    public Estadisticas conVictoria() {
        return new Estadisticas(nombre, ganadas + 1, perdidas, empatadas, elo);
    }

    /** @return una copia con una partida perdida más */
    public Estadisticas conDerrota() {
        return new Estadisticas(nombre, ganadas, perdidas + 1, empatadas, elo);
    }

    /** @return una copia con una partida empatada más */
    public Estadisticas conEmpate() {
        return new Estadisticas(nombre, ganadas, perdidas, empatadas + 1, elo);
    }

    @Override
    public String toString() {
        return nombre + " [" + getPartidas() + " partidas, " + ganadas + "G " + perdidas + "P "
                + empatadas + "E, elo " + elo + "]";
    }

    // Getters
    public String getNombre() {
        return nombre;
    }

    /** @return el total de partidas jugadas (ganadas + perdidas + empatadas) */
    public int getPartidas() {
        return ganadas + perdidas + empatadas;
    }

    public int getGanadas() {
        return ganadas;
    }

    public int getPerdidas() {
        return perdidas;
    }

    public int getEmpatadas() {
        return empatadas;
    }

    public int getElo() {
        return elo;
    }

    /** @return el porcentaje de partidas ganadas, de 0 a 100 (0 si no ha jugado ninguna) */
    public double getPorcentajeVictorias() {
        int partidas = getPartidas();
        return partidas == 0 ? 0.0 : 100.0 * ganadas / partidas;
    }
}
