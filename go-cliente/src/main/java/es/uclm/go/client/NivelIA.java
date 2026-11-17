package es.uclm.go.client;

import es.uclm.go.common.ia.IAHeuristica;
import es.uclm.go.common.ia.IAMonteCarlo;
import es.uclm.go.common.ia.IAPuct;
import es.uclm.go.common.ia.JugadorIA;

/**
 * Niveles del modo automático: qué IA juega y cuánto piensa en cada jugada.
 */
public enum NivelIA {

    /** Reglas sencillas (capturar, salvar, no meterse en atari...): decide al instante. */
    FACIL("Fácil", 0),
    /** Búsqueda Monte Carlo: piensa 1 segundo por jugada. */
    NORMAL("Normal", 1000),
    /** Monte Carlo con patrones aprendidos: piensa 3 segundos por jugada. */
    DIFICIL("Difícil", 3000),
    /** Red neuronal propia con búsqueda PUCT (como AlphaGo Zero): 3 segundos. Solo 9x9; en otros tamaños, como Difícil. */
    EXPERTA("Experta", 3000);

    // Atributos
    private final String nombre;
    private final long tiempoMs;

    // Constructores
    NivelIA(String nombre, long tiempoMs) {
        this.nombre = nombre;
        this.tiempoMs = tiempoMs;
    }

    // Metodos
    /** @return una IA nueva de este nivel (cada partida usa la suya) */
    public JugadorIA crearIA() {
        return switch (this) {
            case FACIL -> new IAHeuristica();
            case NORMAL -> new IAMonteCarlo();
            case DIFICIL -> IAMonteCarlo.dificil();
            case EXPERTA -> IAPuct.experta();
        };
    }

    /** Lo que se ve en los desplegables. */
    @Override
    public String toString() {
        return nombre;
    }

    // Getters
    public String getNombre() {
        return nombre;
    }

    /** @return cuánto piensa en cada jugada (0 = lo que tarde, que es casi nada) */
    public long getTiempoMs() {
        return tiempoMs;
    }
}
