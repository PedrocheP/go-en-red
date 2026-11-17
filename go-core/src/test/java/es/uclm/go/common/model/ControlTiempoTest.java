package es.uclm.go.common.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControlTiempoTest {

    @Test
    void guardaLosTresValores() {
        ControlTiempo c = new ControlTiempo(600, 30, 3);

        assertEquals(600, c.getPrincipalS());
        assertEquals(30, c.getByoyomiS());
        assertEquals(3, c.getPeriodos());
        assertTrue(c.tieneLimite());
    }

    @Test
    void conTodoACeroNoHayLimite() {
        assertFalse(ControlTiempo.SIN_LIMITE.tieneLimite());
        assertFalse(new ControlTiempo(0, 0, 0).tieneLimite());
        assertTrue(new ControlTiempo(0, 20, 5).tieneLimite());   // solo byo-yomi también es un límite
    }

    @Test
    void rechazaValoresNegativosYByoyomiAMedias() {
        assertThrows(IllegalArgumentException.class, () -> new ControlTiempo(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ControlTiempo(60, -30, 3));
        assertThrows(IllegalArgumentException.class, () -> new ControlTiempo(60, 30, 0));   // segundos sin periodos
        assertThrows(IllegalArgumentException.class, () -> new ControlTiempo(60, 0, 3));    // periodos sin segundos
    }

    @Test
    void dosControlesConLosMismosValoresSonIguales() {
        assertEquals(new ControlTiempo(600, 30, 3), new ControlTiempo(600, 30, 3));
        assertEquals(new ControlTiempo(600, 30, 3).hashCode(), new ControlTiempo(600, 30, 3).hashCode());
        assertNotEquals(new ControlTiempo(600, 30, 3), new ControlTiempo(600, 30, 5));
        assertEquals(ControlTiempo.SIN_LIMITE, new ControlTiempo(0, 0, 0));
    }

    @Test
    void seEscribeComoLoDiriaUnJugador() {
        assertEquals("10 min + 3x30 s", new ControlTiempo(600, 30, 3).toString());
        assertEquals("5 min", new ControlTiempo(300, 0, 0).toString());
        assertEquals("90 s", new ControlTiempo(90, 0, 0).toString());
        assertEquals("5x20 s", new ControlTiempo(0, 20, 5).toString());
        assertEquals("Sin límite", ControlTiempo.SIN_LIMITE.toString());
    }
}
