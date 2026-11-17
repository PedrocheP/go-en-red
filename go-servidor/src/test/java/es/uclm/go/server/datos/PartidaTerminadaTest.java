package es.uclm.go.server.datos;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Protocol;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartidaTerminadaTest {

    // Atributos
    private final LocalDateTime inicio = LocalDateTime.of(2026, 11, 2, 10, 0);
    private final LocalDateTime fin = inicio.plusMinutes(20);

    /** Partida 9x9 con los datos indicados y sin movimientos. */
    private PartidaTerminada partida(Piedra ganador, String motivo, Score puntos) {
        return new PartidaTerminada("ana", "luis", ganador, motivo, 9, 7.5, puntos, inicio, fin, List.of());
    }

    // Movimiento

    @Test
    void unaJugadaTieneCasillaYUnPaseNo() {
        Movimiento jugada = Movimiento.colocar(1, Piedra.NEGRA, new Point(2, 3), 1, 1500);
        Movimiento pase = Movimiento.pase(2, Piedra.BLANCA, 800);

        assertEquals(Movimiento.Tipo.JUGADA, jugada.getTipo());
        assertEquals(new Point(2, 3), jugada.getCasilla().get());
        assertEquals(1, jugada.getCapturas());
        assertEquals(Movimiento.Tipo.PASE, pase.getTipo());
        assertTrue(pase.getCasilla().isEmpty());
        assertEquals(0, pase.getCapturas());
    }

    @Test
    void movimientosNoValidosDanError() {
        assertThrows(IllegalArgumentException.class, () -> Movimiento.pase(0, Piedra.NEGRA, 10));
        assertThrows(IllegalArgumentException.class, () -> Movimiento.pase(1, Piedra.VACIA, 10));
        assertThrows(IllegalArgumentException.class, () -> Movimiento.pase(1, Piedra.NEGRA, -1));
        assertThrows(IllegalArgumentException.class, () -> Movimiento.colocar(1, Piedra.NEGRA, null, 0, 10));
        assertThrows(IllegalArgumentException.class,
                () -> Movimiento.colocar(1, Piedra.NEGRA, new Point(0, 0), -1, 10));
    }

    // PartidaTerminada

    @Test
    void porPuntosGuardaLaPuntuacion() {
        PartidaTerminada p = partida(Piedra.BLANCA, Protocol.MOTIVO_PUNTOS, new Score(30, 37.5));

        assertEquals(37.5, p.getPuntos().get().getBlancas());
        assertEquals(Piedra.BLANCA, p.getGanador());
    }

    @Test
    void porAbandonoNoHayPuntos() {
        PartidaTerminada p = partida(Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, null);

        assertTrue(p.getPuntos().isEmpty());
    }

    @Test
    void losPuntosTienenQueCuadrarConElMotivoYElGanador() {
        assertThrows(IllegalArgumentException.class,
                () -> partida(Piedra.NEGRA, Protocol.MOTIVO_PUNTOS, null));
        assertThrows(IllegalArgumentException.class,
                () -> partida(Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, new Score(10, 5)));
        assertThrows(IllegalArgumentException.class,
                () -> partida(Piedra.NEGRA, Protocol.MOTIVO_PUNTOS, new Score(5, 10)));
    }

    @Test
    void soloSePuedeEmpatarPorPuntos() {
        assertEquals(Piedra.VACIA, partida(Piedra.VACIA, Protocol.MOTIVO_PUNTOS, new Score(10, 10)).getGanador());
        assertThrows(IllegalArgumentException.class,
                () -> partida(Piedra.VACIA, Protocol.MOTIVO_DESCONEXION, null));
    }

    @Test
    void datosQueFaltanONoSonValidosDanError() {
        assertThrows(IllegalArgumentException.class, () -> partida(null, Protocol.MOTIVO_ABANDONO, null));
        assertThrows(IllegalArgumentException.class, () -> partida(Piedra.NEGRA, "RAYO", null));
        assertThrows(IllegalArgumentException.class, () -> new PartidaTerminada("ana", "luis", Piedra.NEGRA,
                Protocol.MOTIVO_ABANDONO, 10, 7.5, null, inicio, fin, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new PartidaTerminada("ana", "luis", Piedra.NEGRA,
                Protocol.MOTIVO_ABANDONO, 9, 7.5, null, fin, inicio, List.of()));
    }

    @Test
    void guardaUnaCopiaDeLosMovimientos() {
        List<Movimiento> lista = new ArrayList<>();
        lista.add(Movimiento.abandono(1, Piedra.NEGRA, 100));
        PartidaTerminada p = new PartidaTerminada("ana", "luis", Piedra.BLANCA, Protocol.MOTIVO_ABANDONO,
                9, 7.5, null, inicio, fin, lista);

        lista.clear();

        assertEquals(1, p.getMovimientos().size());
        assertThrows(UnsupportedOperationException.class, () -> p.getMovimientos().clear());
    }
}
