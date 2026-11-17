package es.uclm.go.common.model;

import es.uclm.go.common.model.GameState.Fase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReproductorPartidaTest {

    /** Negras en (1,0), blancas en (0,0) y negras en (0,1): las negras capturan la piedra de la esquina. */
    private static final List<Movimiento> CAPTURA = List.of(
            Movimiento.colocar(1, Piedra.NEGRA, new Point(1, 0), 0, 100),
            Movimiento.colocar(2, Piedra.BLANCA, new Point(0, 0), 0, 100),
            Movimiento.colocar(3, Piedra.NEGRA, new Point(0, 1), 1, 100));

    @Test
    void alPrincipioElTableroEstaVacio() {
        ReproductorPartida r = new ReproductorPartida(9, 7.5, CAPTURA);

        GameState inicio = r.estadoEn(0);

        assertEquals(3, r.getTotal());
        assertEquals(Piedra.NEGRA, inicio.getTurno());
        assertEquals(Piedra.VACIA, inicio.getTablero().get(new Point(1, 0)));
    }

    @Test
    void reconstruyeLaPosicionConSusCapturas() {
        ReproductorPartida r = new ReproductorPartida(9, 7.5, CAPTURA);

        GameState antes = r.estadoEn(2);
        GameState despues = r.estadoEn(3);

        assertEquals(Piedra.BLANCA, antes.getTablero().get(new Point(0, 0)));
        assertEquals(Piedra.VACIA, despues.getTablero().get(new Point(0, 0)));
        assertEquals(1, despues.getCapturas(Piedra.NEGRA));
        assertEquals(new Point(0, 1), despues.getUltimaJugada());
        assertEquals(Piedra.NEGRA, r.getMovimiento(3).getColor());
    }

    @Test
    void siTrasDosPasesSeSigueJugandoSeReanuda() {
        ReproductorPartida r = new ReproductorPartida(9, 7.5, List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 100),
                Movimiento.pase(2, Piedra.BLANCA, 100),
                Movimiento.pase(3, Piedra.NEGRA, 100),
                Movimiento.colocar(4, Piedra.BLANCA, new Point(3, 3), 0, 100)));

        assertEquals(Fase.RECUENTO, r.estadoEn(3).getFase());
        assertEquals(Fase.JUGANDO, r.estadoEn(4).getFase());
        assertEquals(Piedra.BLANCA, r.estadoEn(4).getTablero().get(new Point(3, 3)));
    }

    @Test
    void unAbandonoTerminaLaPartida() {
        ReproductorPartida r = new ReproductorPartida(9, 7.5, List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 100),
                Movimiento.abandono(2, Piedra.BLANCA, 100)));

        GameState fin = r.estadoEn(2);

        assertEquals(Fase.TERMINADA, fin.getFase());
        assertEquals(Piedra.NEGRA, fin.getGanador());
    }

    @Test
    void cadaLlamadaDevuelveUnEstadoNuevo() {
        ReproductorPartida r = new ReproductorPartida(9, 7.5, CAPTURA);

        GoRules.jugar(r.estadoEn(1), Piedra.BLANCA, new Point(8, 8));   // se modifica una copia

        assertEquals(Piedra.VACIA, r.estadoEn(1).getTablero().get(new Point(8, 8)));
    }

    @Test
    void movimientosImposiblesOFueraDeRangoDanError() {
        assertThrows(IllegalArgumentException.class, () -> new ReproductorPartida(9, 7.5, List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 100),
                Movimiento.colocar(2, Piedra.BLANCA, new Point(4, 4), 0, 100))));
        assertThrows(IllegalArgumentException.class, () -> new ReproductorPartida(9, 7.5, List.of(
                Movimiento.colocar(1, Piedra.BLANCA, new Point(4, 4), 0, 100))));   // empiezan negras
        ReproductorPartida r = new ReproductorPartida(9, 7.5, CAPTURA);
        assertThrows(IllegalArgumentException.class, () -> r.estadoEn(4));
        assertThrows(IllegalArgumentException.class, () -> r.estadoEn(-1));
    }
}
