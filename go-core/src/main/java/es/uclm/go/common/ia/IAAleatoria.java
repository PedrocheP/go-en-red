package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * La IA más sencilla: juega en una intersección legal al azar, sin rellenar sus propios ojos,
 * y pasa cuando no le queda ninguna. Sirve de referencia para medir a las demás.
 */
public final class IAAleatoria implements JugadorIA {

    // Atributos
    private final Random azar;

    // Constructores
    public IAAleatoria() {
        this(new Random());
    }

    /** @param azar el generador de números aleatorios (con semilla fija, las partidas se repiten) */
    public IAAleatoria(Random azar) {
        this.azar = azar;
    }

    // Metodos
    @Override
    public Optional<Point> decidir(GameState estado, long tiempoMs) {
        TableroRapido t = TableroRapido.desde(estado);
        int yo = t.getTurno();
        List<Integer> candidatas = new ArrayList<>();
        for (int c = 0; c < t.getCasillas(); c++) {
            if (t.esLegal(c) && !t.esOjo(c, yo)) {
                candidatas.add(c);
            }
        }
        // Se prueban en orden aleatorio hasta dar con una que GoRules también acepte (superko)
        while (!candidatas.isEmpty()) {
            int c = candidatas.remove(azar.nextInt(candidatas.size()));
            Point p = t.punto(c);
            if (GoRules.esLegal(estado, estado.getTurno(), p)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    @Override
    public String getNombre() {
        return "Aleatoria";
    }
}
