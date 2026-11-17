package es.uclm.go.common.ia;

import es.uclm.go.common.model.Piedra;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de Torneo: el ajuste del Elo y un torneo pequeño de verdad. */
class TorneoTest {

    @Test
    void ganarTresDeCadaCuatroSonUnos190Puntos() {
        double[][] ganadas = {{0, 75}, {25, 0}};
        double[][] total = {{0, 100}, {100, 0}};
        double[] elo = Torneo.ajustarElo(ganadas, total);
        assertEquals(0, elo[0], 1e-9);
        // 400 * log10(3) = 190,8
        assertEquals(-190.8, elo[1], 0.5);
    }

    @Test
    void elEloEsTransitivo() {
        // A gana a B el 76 % y B a C el 76 %: C queda unos 400 por debajo de A
        double[][] ganadas = {{0, 76, 0}, {24, 0, 76}, {0, 24, 0}};
        double[][] total = {{0, 100, 0}, {100, 0, 100}, {0, 100, 0}};
        double[] elo = Torneo.ajustarElo(ganadas, total);
        assertEquals(2 * elo[1], elo[2], 1);
        assertTrue(elo[2] < -350);
    }

    @Test
    void unTorneoPequeno() {
        Torneo t = new Torneo();
        t.anadir("Aleatoria", s -> new IAAleatoria(new Random(s)));
        t.anadir("facil");
        assertDoesNotThrowInterrupted(() -> t.jugar(4, 0, 2));
        double[] elo = t.elo();
        assertEquals(0, elo[0], 1e-9);
        assertTrue(elo[1] > 0, "Fácil gana a la aleatoria");
        String informe = t.informe(4, 0, new Random(1));
        assertTrue(informe.contains("| Fácil |"));
        assertTrue(informe.contains("Intervalo 95 %"));
    }

    @Test
    void unaPartidaTieneGanador() {
        Piedra g = Torneo.partida(new IAHeuristica(new Random(1)), new IAHeuristica(new Random(2)), 0,
                new Random(3));
        assertNotEquals(Piedra.VACIA, g);
    }

    @Test
    void rechazaParticipantesDesconocidos() {
        assertThrows(IllegalArgumentException.class, () -> new Torneo().anadir("superhumana"));
    }

    private interface Jugar {
        void jugar() throws InterruptedException;
    }

    private static void assertDoesNotThrowInterrupted(Jugar j) {
        try {
            j.jugar();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
