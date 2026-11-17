package es.uclm.go.server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LectorLineasTest {

    private static LectorLineas lector(String texto, int maximo) {
        return new LectorLineas(new StringReader(texto), maximo);
    }

    @Test
    void leeLasLineasEnOrdenYAcabaEnNull() throws IOException {
        LectorLineas lector = lector("LOGIN|ana|1234\nPING\n", 100);

        assertEquals("LOGIN|ana|1234", lector.leerLinea());
        assertEquals("PING", lector.leerLinea());
        assertNull(lector.leerLinea());
    }

    @Test
    void admiteLineasTerminadasEnRetornoYSalto() throws IOException {
        LectorLineas lector = lector("PING\r\nPASS\r\n", 100);

        assertEquals("PING", lector.leerLinea());
        assertEquals("PASS", lector.leerLinea());
    }

    @Test
    void unaLineaVaciaEsUnaLineaVacia() throws IOException {
        LectorLineas lector = lector("\nPING\n", 100);

        assertEquals("", lector.leerLinea());
        assertEquals("PING", lector.leerLinea());
    }

    @Test
    void loQueQuedaSinSaltoDeLineaNoEsUnMensaje() throws IOException {
        LectorLineas lector = lector("PING\nMOVE|3", 100);

        assertEquals("PING", lector.leerLinea());
        assertNull(lector.leerLinea());
    }

    @Test
    void unaLineaJustoDelMaximoSeAdmite() throws IOException {
        LectorLineas lector = lector("12345\n", 5);

        assertEquals("12345", lector.leerLinea());
    }

    @Test
    void unaLineaDemasiadoLargaLanzaIOException() {
        LectorLineas lector = lector("123456\n", 5);

        assertThrows(IOException.class, lector::leerLinea);
    }

    @Test
    void unaLineaSinFinTambienSeCortaAlLlegarAlMaximo() {
        LectorLineas lector = lector("x".repeat(10_000), 100);   // nunca llega el salto de línea

        assertThrows(IOException.class, lector::leerLinea);
    }
}
