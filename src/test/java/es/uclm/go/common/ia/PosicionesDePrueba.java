package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;

import java.util.ArrayList;
import java.util.List;

/** Para los tests de la IA: crea partidas a partir de un dibujo del tablero. */
final class PosicionesDePrueba {

    // Constructores
    private PosicionesDePrueba() {
    }

    // Metodos
    /**
     * Crea una partida de verdad (con GoRules) con las piedras del dibujo: una fila de texto por
     * cada y, con 'X' negras, 'O' blancas y '.' vacías. Las piedras se colocan alternando colores;
     * el color que tiene menos pasa las veces necesarias, pero AL PRINCIPIO, para que al final no
     * quede ningún pase seguido (la IA creería que el rival acaba de pasar).
     *
     * @param leToca a quién le toca jugar en la posición final
     * @param filas  el dibujo, de y = 0 hacia abajo (tantas filas como columnas)
     */
    static GameState desde(Piedra leToca, String... filas) {
        int tamano = filas.length;
        List<Point> negras = new ArrayList<>();
        List<Point> blancas = new ArrayList<>();
        for (int y = 0; y < tamano; y++) {
            for (int x = 0; x < tamano; x++) {
                char c = filas[y].charAt(x);
                if (c == 'X') {
                    negras.add(new Point(x, y));
                } else if (c == 'O') {
                    blancas.add(new Point(x, y));
                }
            }
        }
        // Empiezan negras: si le toca a negras, las dos hacen las mismas jugadas; si no, negras una más
        int turnosNegras = Math.max(negras.size(), leToca == Piedra.NEGRA ? blancas.size() : blancas.size() + 1);
        int turnosBlancas = leToca == Piedra.NEGRA ? turnosNegras : turnosNegras - 1;
        int pasesNegras = turnosNegras - negras.size();
        int pasesBlancas = turnosBlancas - blancas.size();
        GameState g = new GameState(tamano, 7.5);
        int n = 0;
        int b = 0;
        for (int i = 0; i < turnosNegras + turnosBlancas; i++) {
            Piedra turno = g.getTurno();
            if (turno == Piedra.NEGRA && pasesNegras > 0) {
                GoRules.pasar(g, turno);
                pasesNegras--;
            } else if (turno == Piedra.BLANCA && pasesBlancas > 0) {
                GoRules.pasar(g, turno);
                pasesBlancas--;
            } else {
                Point p = turno == Piedra.NEGRA ? negras.get(n++) : blancas.get(b++);
                ResultadoJugada r = GoRules.jugar(g, turno, p);
                if (r.getTipo() != ResultadoJugada.Tipo.OK) {
                    throw new IllegalArgumentException("El dibujo no se puede construir en " + p + ": " + r.getTipo());
                }
            }
        }
        return g;
    }
}
