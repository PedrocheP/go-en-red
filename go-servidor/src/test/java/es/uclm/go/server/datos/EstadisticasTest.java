package es.uclm.go.server.datos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EstadisticasTest {

    @Test
    void unJugadorNuevoNoTienePartidasYTieneElEloInicial() {
        Estadisticas e = Estadisticas.nuevas("ana");

        assertEquals("ana", e.getNombre());
        assertEquals(0, e.getPartidas());
        assertEquals(Estadisticas.ELO_INICIAL, e.getElo());
        assertEquals(0.0, e.getPorcentajeVictorias());   // sin dividir entre cero
    }

    @Test
    void cadaResultadoSumaUnaPartidaSinCambiarElOriginal() {
        Estadisticas inicial = Estadisticas.nuevas("ana");

        Estadisticas e = inicial.conVictoria().conVictoria().conDerrota().conEmpate();

        assertEquals(4, e.getPartidas());
        assertEquals(2, e.getGanadas());
        assertEquals(1, e.getPerdidas());
        assertEquals(1, e.getEmpatadas());
        assertEquals(0, inicial.getPartidas());          // el original no ha cambiado
    }

    @Test
    void porcentajeDeVictorias() {
        Estadisticas e = new Estadisticas("ana", 3, 1, 0, 1200);

        assertEquals(75.0, e.getPorcentajeVictorias());
    }

    @Test
    void contadoresNegativosDanError() {
        assertThrows(IllegalArgumentException.class, () -> new Estadisticas("ana", -1, 0, 0, 1200));
    }
}
