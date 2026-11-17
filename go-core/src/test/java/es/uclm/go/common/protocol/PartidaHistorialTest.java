package es.uclm.go.common.protocol;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartidaHistorialTest {

    // Atributos
    private final LocalDateTime fecha = LocalDateTime.of(2026, 11, 2, 15, 48, 49);

    @Test
    void seEscribeYSeLeeIgualPorPuntosYConElo() {
        PartidaHistorial original = new PartidaHistorial(7, fecha, 9, Piedra.BLANCA, "luis", Piedra.BLANCA,
                Protocol.MOTIVO_PUNTOS, new Score(30, 37.5), 61, 1216, 16);

        List<String> elemento = original.aElemento();
        PartidaHistorial leida = PartidaHistorial.desdeElemento(elemento);

        assertEquals(List.of("7", "2026-11-02T15:48:49", "9", "BLANCA", "luis", "BLANCA", "PUNTOS",
                "30.0", "37.5", "61", "1216", "16"), elemento);
        assertEquals(7, leida.getId());
        assertEquals(fecha, leida.getFecha());
        assertEquals("luis", leida.getRival());
        assertEquals(37.5, leida.getPuntos().get().getBlancas());
        assertEquals(PartidaHistorial.Resultado.GANADA, leida.getResultado());
        assertEquals(61, leida.getMovimientos());
        assertEquals(1216, leida.getElo().getAsInt());
        assertEquals(16, leida.getCambioElo().getAsInt());
    }

    @Test
    void sinPuntosSinEloYConElRivalEliminado() {
        PartidaHistorial original = new PartidaHistorial(3, fecha, 13, Piedra.NEGRA, "", Piedra.BLANCA,
                Protocol.MOTIVO_ABANDONO, null, 12, null, null);

        PartidaHistorial leida = PartidaHistorial.desdeElemento(original.aElemento());

        assertEquals("", leida.getRival());
        assertTrue(leida.getPuntos().isEmpty());
        assertTrue(leida.getElo().isEmpty());
        assertTrue(leida.getCambioElo().isEmpty());
        assertEquals(PartidaHistorial.Resultado.PERDIDA, leida.getResultado());
    }

    @Test
    void elResultadoDependeDelColorDelDuenoDelHistorial() {
        assertEquals(PartidaHistorial.Resultado.GANADA, new PartidaHistorial(1, fecha, 9, Piedra.NEGRA, "x",
                Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, null, 1, null, null).getResultado());
        assertEquals(PartidaHistorial.Resultado.EMPATADA, new PartidaHistorial(1, fecha, 9, Piedra.NEGRA, "x",
                Piedra.VACIA, Protocol.MOTIVO_PUNTOS, new Score(10, 10), 1, null, null).getResultado());
    }

    @Test
    void sobreLaRedViajaDentroDeUnaListaDelProtocolo() {
        PartidaHistorial a = new PartidaHistorial(1, fecha, 9, Piedra.NEGRA, "luis", Piedra.NEGRA,
                Protocol.MOTIVO_ABANDONO, null, 5, 1216, 16);
        PartidaHistorial b = new PartidaHistorial(2, fecha.plusHours(1), 19, Piedra.BLANCA, "eva", Piedra.VACIA,
                Protocol.MOTIVO_PUNTOS, new Score(180.5, 180.5), 250, 1199, -17);

        String texto = Protocol.unirLista(List.of(a.aElemento(), b.aElemento()));
        List<List<String>> elementos = Protocol.separarLista(texto);

        assertEquals("eva", PartidaHistorial.desdeElemento(elementos.get(1)).getRival());
        assertEquals(-17, PartidaHistorial.desdeElemento(elementos.get(1)).getCambioElo().getAsInt());
        assertEquals(5, PartidaHistorial.desdeElemento(elementos.get(0)).getMovimientos());
    }

    @Test
    void datosConMalFormatoDanError() {
        assertThrows(IllegalArgumentException.class, () -> PartidaHistorial.desdeElemento(List.of("1", "2")));
        assertThrows(IllegalArgumentException.class, () -> PartidaHistorial.desdeElemento(
                List.of("1", "ayer", "9", "NEGRA", "x", "NEGRA", "ABANDONO", "", "", "3", "", "")));
        assertThrows(IllegalArgumentException.class, () -> PartidaHistorial.desdeElemento(
                List.of("1", "2026-11-02T15:48", "9", "ROJA", "x", "NEGRA", "ABANDONO", "", "", "3", "", "")));
        assertThrows(IllegalArgumentException.class, () -> new PartidaHistorial(1, fecha, 9, Piedra.VACIA, "x",
                Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, null, 1, null, null));
        assertThrows(IllegalArgumentException.class, () -> new PartidaHistorial(1, fecha, 9, Piedra.NEGRA, "x",
                Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, null, 1, 1216, null));   // el Elo sin su cambio
    }
}
