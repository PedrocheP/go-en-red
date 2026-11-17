package es.uclm.go.common.model;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ScoreCalculatorTest {

    // Ayudas para montar tableros de prueba
    private static final Piedra NEGRA = Piedra.NEGRA;
    private static final Piedra BLANCA = Piedra.BLANCA;

    /** Rellena una columna entera del tablero con piedras de un color. */
    private static void columna(Board b, int x, Piedra color) {
        for (int y = 0; y < b.getTamano(); y++) {
            b.set(new Point(x, y), color);
        }
    }

    /** Tablero 5x5 con un muro negro en la columna 1 y otro blanco en la columna 3. */
    private static Board dosMuros() {
        Board b = new Board(5);
        columna(b, 1, NEGRA);
        columna(b, 3, BLANCA);
        return b;
    }

    /** Tablero 5x5 con un muro negro en la columna 2 y una piedra blanca aislada en la esquina. */
    private static Board muroNegroConPiedraBlancaEnLaEsquina() {
        Board b = new Board(5);
        columna(b, 2, NEGRA);
        b.set(new Point(0, 0), BLANCA);
        return b;
    }

    @Test
    void tableroVacioSoloSumaElKomi() {
        Score s = ScoreCalculator.calcular(new Board(9), Set.of(), 7.5);

        assertEquals(0.0, s.getNegras());
        assertEquals(7.5, s.getBlancas());
        assertEquals(BLANCA, s.getGanador());
    }

    @Test
    void unaPiedraSolaDominaTodoElTablero() {
        Board b = new Board(9);
        b.set(new Point(4, 4), NEGRA);

        Score s = ScoreCalculator.calcular(b, Set.of(), 7.5);

        assertEquals(81.0, s.getNegras());   // 1 piedra + 80 casillas de territorio
        assertEquals(NEGRA, s.getGanador());
    }

    @Test
    void cadaJugadorSumaPiedrasYTerritorioPropio() {
        Score s = ScoreCalculator.calcular(dosMuros(), Set.of(), 0.5);

        assertEquals(10.0, s.getNegras());   // 5 piedras + 5 casillas de la columna 0
        assertEquals(10.5, s.getBlancas());  // 5 piedras + 5 casillas de la columna 4 + komi
        assertEquals(BLANCA, s.getGanador());
    }

    @Test
    void laZonaTocadaPorLosDosColoresNoCuentaParaNadie() {
        // La columna 2 (entre los dos muros) toca a negro y a blanco: es "tierra de nadie"
        Score s = ScoreCalculator.calcular(dosMuros(), Set.of(), 0.0);

        assertEquals(10.0, s.getNegras());
        assertEquals(10.0, s.getBlancas());
    }

    @Test
    void unaPiedraRivalVivaAnulaElTerritorio() {
        Score s = ScoreCalculator.calcular(muroNegroConPiedraBlancaEnLaEsquina(), Set.of(), 0.5);

        // Lado izquierdo: la piedra blanca toca a las dos partes y anula ese territorio negro
        assertEquals(15.0, s.getNegras());   // 5 piedras + 10 casillas del lado derecho
        assertEquals(1.5, s.getBlancas());   // 1 piedra + komi
    }

    @Test
    void laPiedraMuertaSeRetiraYSuLugarEsTerritorioDelRival() {
        Score s = ScoreCalculator.calcular(
                muroNegroConPiedraBlancaEnLaEsquina(), Set.of(new Point(0, 0)), 0.5);

        assertEquals(25.0, s.getNegras());   // 5 piedras + 10 a la izquierda + 10 a la derecha
        assertEquals(0.5, s.getBlancas());   // solo el komi
        assertEquals(NEGRA, s.getGanador());
    }

    @Test
    void marcarPiedrasMuertasNoModificaElTableroOriginal() {
        Board b = muroNegroConPiedraBlancaEnLaEsquina();

        ScoreCalculator.calcular(b, Set.of(new Point(0, 0)), 0.5);

        assertEquals(BLANCA, b.get(0, 0));
    }

    @Test
    void conKomiEnteroPuedeHaberEmpate() {
        Score s = ScoreCalculator.calcular(dosMuros(), Set.of(), 0.0);

        assertEquals(Piedra.VACIA, s.getGanador());
    }

    @Test
    void losPuntosMuertosFueraDelTableroSeIgnoran() {
        Score sin = ScoreCalculator.calcular(dosMuros(), Set.of(), 0.5);
        Score con = ScoreCalculator.calcular(dosMuros(), Set.of(new Point(50, 50)), 0.5);

        assertEquals(sin.getNegras(), con.getNegras());
        assertEquals(sin.getBlancas(), con.getBlancas());
    }

    @Test
    void elTerritorioIncluyeLasCasillasRodeadasPorUnSoloColor() {
        Map<Point, Piedra> t = ScoreCalculator.territorio(dosMuros(), Set.of());

        assertEquals(10, t.size());   // columna 0 para negro y columna 4 para blanco
        for (int y = 0; y < 5; y++) {
            assertEquals(NEGRA, t.get(new Point(0, y)));
            assertEquals(BLANCA, t.get(new Point(4, y)));
        }
    }

    @Test
    void lasCasillasNeutralesNoAparecenEnElTerritorio() {
        Map<Point, Piedra> t = ScoreCalculator.territorio(dosMuros(), Set.of());

        for (int y = 0; y < 5; y++) {
            assertFalse(t.containsKey(new Point(2, y)));   // columna 2: toca a los dos colores
        }
    }

    @Test
    void elHuecoDeLaPiedraMuertaEsTerritorioDelRival() {
        Map<Point, Piedra> t = ScoreCalculator.territorio(
                muroNegroConPiedraBlancaEnLaEsquina(), Set.of(new Point(0, 0)));

        assertEquals(NEGRA, t.get(new Point(0, 0)));
        assertEquals(20, t.size());   // 10 casillas a cada lado del muro, todas negras
    }
}
