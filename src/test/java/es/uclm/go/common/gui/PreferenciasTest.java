package es.uclm.go.common.gui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreferenciasTest {

    private final Preferencias p = Preferencias.deprueba("PreferenciasTest");

    @AfterEach
    void borrar() {
        p.borrar();
    }

    @Test
    void sinNadaGuardadoDaLosValoresPorDefecto() {
        assertEquals("localhost", p.getServidor("localhost"));
        assertEquals(5000, p.getPuerto(5000));
        assertEquals("", p.getNombre());
        assertTrue(p.isSonido());
        assertTrue(p.isCoordenadas());
        assertFalse(p.isTerritorio());
    }

    @Test
    void loGuardadoSeRecuerda() {
        p.setServidor("192.168.1.23");
        p.setPuerto(6000);
        p.setNombre("ana");
        p.setSonido(false);
        p.setTerritorio(true);

        assertSame(p, Preferencias.get());   // el programa usa estas mientras dura el test
        assertEquals("192.168.1.23", Preferencias.get().getServidor("localhost"));
        assertEquals(6000, Preferencias.get().getPuerto(5000));
        assertEquals("ana", Preferencias.get().getNombre());
        assertFalse(Preferencias.get().isSonido());
        assertTrue(Preferencias.get().isTerritorio());
    }
}
