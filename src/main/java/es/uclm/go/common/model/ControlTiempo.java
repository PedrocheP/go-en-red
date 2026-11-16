package es.uclm.go.common.model;

/**
 * El tiempo con el que se juega una partida. Es inmutable. Tiene dos partes:
 * <ul>
 *   <li>el <b>tiempo principal</b>: una reserva que cada jugador gasta mientras piensa;</li>
 *   <li>el <b>byo-yomi</b> japonés, cuando la reserva se acaba: varios periodos de unos
 *       segundos. Si se juega antes de que acabe el periodo, no se gasta (el siguiente turno
 *       vuelve a tener el periodo entero); si se agota, se pierde ese periodo. Quien se queda
 *       sin periodos pierde por tiempo.</li>
 * </ul>
 * Por ejemplo, "10 min + 3x30 s": diez minutos y después tres periodos de treinta segundos.
 * Si todo vale 0, la partida no tiene límite de tiempo.
 */
public final class ControlTiempo {

    // Constantes
    /** Partida sin límite de tiempo. */
    public static final ControlTiempo SIN_LIMITE = new ControlTiempo(0, 0, 0);

    // Atributos
    private final int principalS;
    private final int byoyomiS;
    private final int periodos;

    // Constructores
    /**
     * @param principalS segundos de tiempo principal de cada jugador (0 = sin tiempo principal)
     * @param byoyomiS   segundos de cada periodo de byo-yomi (0 = sin byo-yomi)
     * @param periodos   número de periodos de byo-yomi (0 = sin byo-yomi)
     * @throws IllegalArgumentException si algún valor es negativo, o si se indican segundos de
     *                                  byo-yomi sin periodos o periodos sin segundos
     */
    public ControlTiempo(int principalS, int byoyomiS, int periodos) {
        if (principalS < 0 || byoyomiS < 0 || periodos < 0) {
            throw new IllegalArgumentException("Los tiempos no pueden ser negativos.");
        }
        if ((byoyomiS == 0) != (periodos == 0)) {
            throw new IllegalArgumentException("El byo-yomi necesita segundos y número de periodos.");
        }
        this.principalS = principalS;
        this.byoyomiS = byoyomiS;
        this.periodos = periodos;
    }

    // Metodos
    /** @return true si la partida tiene límite de tiempo */
    public boolean tieneLimite() {
        return principalS > 0 || periodos > 0;
    }

    @Override
    public boolean equals(Object otro) {
        return otro instanceof ControlTiempo c
                && c.principalS == principalS && c.byoyomiS == byoyomiS && c.periodos == periodos;
    }

    @Override
    public int hashCode() {
        return (principalS * 31 + byoyomiS) * 31 + periodos;
    }

    /** Por ejemplo "10 min + 3x30 s", "5 min", "5x20 s" o "Sin límite". */
    @Override
    public String toString() {
        if (!tieneLimite()) {
            return "Sin límite";
        }
        String principal = principalS % 60 == 0 ? principalS / 60 + " min" : principalS + " s";
        String byoyomi = periodos + "x" + byoyomiS + " s";
        if (periodos == 0) {
            return principal;
        }
        return principalS == 0 ? byoyomi : principal + " + " + byoyomi;
    }

    // Getters
    /** @return segundos de tiempo principal de cada jugador */
    public int getPrincipalS() {
        return principalS;
    }

    /** @return segundos de cada periodo de byo-yomi */
    public int getByoyomiS() {
        return byoyomiS;
    }

    /** @return número de periodos de byo-yomi */
    public int getPeriodos() {
        return periodos;
    }
}
