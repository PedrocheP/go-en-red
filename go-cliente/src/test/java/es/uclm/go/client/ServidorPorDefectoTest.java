package es.uclm.go.client;

import es.uclm.go.common.protocol.Protocol;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServidorPorDefectoTest {

    private static Properties props(String... clavesYValores) {
        Properties p = new Properties();
        for (int i = 0; i < clavesYValores.length; i += 2) {
            p.setProperty(clavesYValores[i], clavesYValores[i + 1]);
        }
        return p;
    }

    @Test
    void leeLasTresPropiedades() {
        ServidorPorDefecto s = ServidorPorDefecto.interpretar(
                props("servidor", " homelab.ts.net ", "puerto", "5055", "cifrada", "true"));
        assertEquals("homelab.ts.net", s.servidor());
        assertEquals(5055, s.puerto());
        assertTrue(s.cifrada());
    }

    @Test
    void loQueFaltaOEstaMalSeSustituyePorLoNormal() {
        ServidorPorDefecto vacio = ServidorPorDefecto.interpretar(new Properties());
        assertEquals("localhost", vacio.servidor());
        assertEquals(Protocol.PUERTO_POR_DEFECTO, vacio.puerto());
        assertFalse(vacio.cifrada());
        assertEquals(Protocol.PUERTO_POR_DEFECTO,
                ServidorPorDefecto.interpretar(props("puerto", "abc")).puerto());
        assertEquals(Protocol.PUERTO_POR_DEFECTO,
                ServidorPorDefecto.interpretar(props("puerto", "70000")).puerto());
    }

    @Test
    void elFicheroDelJarSeCarga() {
        ServidorPorDefecto s = ServidorPorDefecto.cargar();
        assertNotNull(s);
        assertFalse(s.servidor().isBlank());
    }
}
