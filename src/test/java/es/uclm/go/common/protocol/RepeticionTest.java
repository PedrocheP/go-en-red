package es.uclm.go.common.protocol;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepeticionTest {

    // Atributos
    private final LocalDateTime fecha = LocalDateTime.of(2026, 11, 2, 15, 48, 49);
    private final List<Movimiento> movimientos = List.of(
            Movimiento.colocar(1, Piedra.NEGRA, new Point(1, 0), 0, 1500),
            Movimiento.colocar(2, Piedra.BLANCA, new Point(0, 0), 0, 800),
            Movimiento.colocar(3, Piedra.NEGRA, new Point(0, 1), 1, 2300),
            Movimiento.pase(4, Piedra.BLANCA, 400),
            Movimiento.abandono(5, Piedra.NEGRA, 100));

    @Test
    void seEscribeYSeLeeIgualPasandoPorUnaLineaDeTexto() {
        Repeticion original = new Repeticion(12, fecha, 9, 7.5, "ana", "luis", Piedra.BLANCA,
                Protocol.MOTIVO_ABANDONO, null, movimientos);

        String linea = original.aMensaje().toLinea();
        Repeticion leida = Repeticion.desdeMensaje(Mensaje.parsear(linea));

        assertTrue(linea.startsWith("REPLAY|12|2026-11-02T15:48:49|9|7.5|ana|luis|BLANCA|ABANDONO|||"
                + "NEGRA,JUGADA,1,0,0,1500;"));
        assertEquals(12, leida.getId());
        assertEquals("luis", leida.getBlancas());
        assertEquals(Piedra.BLANCA, leida.getGanador());
        assertTrue(leida.getPuntos().isEmpty());
        assertEquals(5, leida.getMovimientos().size());
        assertEquals(new Point(0, 1), leida.getMovimientos().get(2).getCasilla().get());
        assertEquals(1, leida.getMovimientos().get(2).getCapturas());
        assertEquals(Movimiento.Tipo.PASE, leida.getMovimientos().get(3).getTipo());
        assertTrue(leida.getMovimientos().get(3).getCasilla().isEmpty());
        assertEquals(Movimiento.Tipo.ABANDONO, leida.getMovimientos().get(4).getTipo());
        assertEquals(5, leida.getMovimientos().get(4).getNumero());
    }

    @Test
    void conPuntosYUnJugadorEliminado() {
        Repeticion original = new Repeticion(3, fecha, 19, 6.5, "", "eva", Piedra.NEGRA,
                Protocol.MOTIVO_PUNTOS, new Score(190, 177.5), List.of());

        Repeticion leida = Repeticion.desdeMensaje(Mensaje.parsear(original.aMensaje().toLinea()));

        assertEquals("", leida.getNegras());
        assertEquals(190.0, leida.getPuntos().get().getNegras());
        assertEquals(6.5, leida.getKomi());
        assertTrue(leida.getMovimientos().isEmpty());
    }

    @Test
    void mensajesConMalFormatoDanError() {
        assertThrows(IllegalArgumentException.class, () -> Repeticion.desdeMensaje(Mensaje.parsear("STATS|1|2")));
        assertThrows(IllegalArgumentException.class, () -> Repeticion.desdeMensaje(Mensaje.parsear("REPLAY|1|2")));
        assertThrows(IllegalArgumentException.class, () -> Repeticion.desdeMensaje(Mensaje.parsear(
                "REPLAY|1|2026-11-02T15:48|9|7.5|a|b|NEGRA|ABANDONO|||NEGRA,JUGADA,,,0,10")));
        assertThrows(IllegalArgumentException.class, () -> Repeticion.desdeMensaje(Mensaje.parsear(
                "REPLAY|1|2026-11-02T15:48|10|7.5|a|b|NEGRA|ABANDONO||| ")));
    }
}
