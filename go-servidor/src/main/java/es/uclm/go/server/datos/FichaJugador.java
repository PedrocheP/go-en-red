package es.uclm.go.server.datos;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Todo lo que el servidor muestra de un jugador registrado: sus estadísticas, cuándo se
 * registró y cuándo entró por última vez. Es inmutable.
 */
public final class FichaJugador {

    // Atributos
    private final Estadisticas estadisticas;
    private final LocalDateTime fechaRegistro;
    private final LocalDateTime ultimoAcceso;   // null si no ha entrado nunca

    // Constructores
    /**
     * @param estadisticas  sus partidas y su Elo
     * @param fechaRegistro cuándo se registró
     * @param ultimoAcceso  cuándo entró por última vez; null si no ha entrado nunca
     * @throws IllegalArgumentException si faltan las estadísticas o la fecha de registro
     */
    public FichaJugador(Estadisticas estadisticas, LocalDateTime fechaRegistro, LocalDateTime ultimoAcceso) {
        if (estadisticas == null || fechaRegistro == null) {
            throw new IllegalArgumentException("Faltan las estadísticas o la fecha de registro.");
        }
        this.estadisticas = estadisticas;
        this.fechaRegistro = fechaRegistro;
        this.ultimoAcceso = ultimoAcceso;
    }

    // Getters
    public Estadisticas getEstadisticas() {
        return estadisticas;
    }

    public LocalDateTime getFechaRegistro() {
        return fechaRegistro;
    }

    /** @return cuándo entró por última vez, o vacío si no ha entrado nunca */
    public Optional<LocalDateTime> getUltimoAcceso() {
        return Optional.ofNullable(ultimoAcceso);
    }
}
