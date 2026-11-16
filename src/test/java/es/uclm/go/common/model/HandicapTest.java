package es.uclm.go.common.model;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandicapTest {

    @Test
    void sinVentajaNoHayPiedras() {
        assertTrue(Handicap.casillas(19, 0).isEmpty());
    }

    @Test
    void enUnTableroDe19VanEnLosPuntosDeLaCuartaLinea() {
        assertEquals(List.of(new Point(15, 3), new Point(3, 15)), Handicap.casillas(19, 2));
        assertEquals(List.of(new Point(15, 3), new Point(3, 15), new Point(15, 15), new Point(3, 3)),
                Handicap.casillas(19, 4));
    }

    @Test
    void conNumeroImparDesdeCincoUnaVaAlCentro() {
        Point centro = new Point(9, 9);

        assertTrue(Handicap.casillas(19, 5).contains(centro));
        assertFalse(Handicap.casillas(19, 6).contains(centro));
        assertTrue(Handicap.casillas(19, 6).containsAll(List.of(new Point(3, 9), new Point(15, 9))));
        assertTrue(Handicap.casillas(19, 7).contains(centro));
        assertFalse(Handicap.casillas(19, 8).contains(centro));
        assertTrue(Handicap.casillas(19, 9).contains(centro));
    }

    @Test
    void enUnTableroDe9VanEnLaTerceraLinea() {
        assertEquals(List.of(new Point(6, 2), new Point(2, 6)), Handicap.casillas(9, 2));
        assertTrue(Handicap.casillas(9, 9).contains(new Point(4, 4)));
    }

    @Test
    void siempreSalenTantasCasillasDistintasComoPiedras() {
        for (int tamano : new int[] {9, 13, 19}) {
            for (int piedras = Handicap.MINIMO; piedras <= Handicap.MAXIMO; piedras++) {
                List<Point> casillas = Handicap.casillas(tamano, piedras);
                assertEquals(piedras, casillas.size());
                assertEquals(piedras, new HashSet<>(casillas).size(), "Hay casillas repetidas");
            }
        }
    }

    @Test
    void unaSolaPiedraOMasDeNueveNoValen() {
        assertTrue(Handicap.esValido(0));
        assertFalse(Handicap.esValido(1));
        assertFalse(Handicap.esValido(10));
        assertFalse(Handicap.esValido(-2));
        assertThrows(IllegalArgumentException.class, () -> Handicap.casillas(19, 1));
        assertThrows(IllegalArgumentException.class, () -> Handicap.casillas(19, 10));
    }

    @Test
    void laPartidaConVentajaEmpiezaConLasPiedrasPuestasYJueganLasBlancas() {
        GameState estado = new GameState(9, 0.5, 3);

        assertEquals(3, estado.getHandicap());
        assertEquals(Piedra.BLANCA, estado.getTurno());
        assertEquals(Piedra.NEGRA, estado.getTablero().get(new Point(6, 2)));
        assertEquals(Piedra.NEGRA, estado.getTablero().get(new Point(2, 6)));
        assertEquals(Piedra.NEGRA, estado.getTablero().get(new Point(6, 6)));
        assertEquals(Piedra.VACIA, estado.getTablero().get(new Point(2, 2)));
        assertEquals(0, estado.getNumeroJugada());

        assertFalse(GoRules.jugar(estado, Piedra.NEGRA, new Point(4, 4)).esValida());    // no le toca
        assertFalse(GoRules.jugar(estado, Piedra.BLANCA, new Point(6, 2)).esValida());   // ocupada
        assertTrue(GoRules.jugar(estado, Piedra.BLANCA, new Point(4, 4)).esValida());
        assertEquals(3, estado.copiar().getHandicap());
    }

    @Test
    void sinVentajaTodoSigueComoSiempre() {
        GameState estado = new GameState(9, 7.5);

        assertEquals(0, estado.getHandicap());
        assertEquals(Piedra.NEGRA, estado.getTurno());
    }

    @Test
    void laRepeticionDeUnaPartidaConVentajaEmpiezaConLasPiedras() {
        List<Movimiento> movimientos = List.of(
                Movimiento.colocar(1, Piedra.BLANCA, new Point(4, 4), 0, 100),
                Movimiento.colocar(2, Piedra.NEGRA, new Point(4, 5), 0, 100));

        ReproductorPartida reproductor = new ReproductorPartida(9, 0.5, 2, movimientos);

        assertEquals(Piedra.NEGRA, reproductor.estadoEn(0).getTablero().get(new Point(6, 2)));
        assertEquals(Piedra.BLANCA, reproductor.estadoEn(1).getTablero().get(new Point(4, 4)));
        // Sin decirle el hándicap, la primera jugada (de blancas) no se puede aplicar
        assertThrows(IllegalArgumentException.class, () -> new ReproductorPartida(9, 0.5, movimientos));
    }
}
