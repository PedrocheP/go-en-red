package es.uclm.go.server;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PeticionHttpTest {

    private static PeticionHttp leer(String texto) throws Exception {
        return PeticionHttp.leer(new ByteArrayInputStream(texto.getBytes(StandardCharsets.ISO_8859_1)));
    }

    private static int codigoDe(String texto) {
        return assertThrows(PeticionHttp.Incorrecta.class, () -> leer(texto)).getCodigo();
    }

    @Test
    void leeLaLineaYLasCabecerasSinDistinguirMayusculas() throws Exception {
        PeticionHttp p = leer("GET /descargas/?x=1 HTTP/1.1\r\nHost: homelab:8080\r\nUpgrade:  websocket \r\n\r\n");
        assertEquals("GET", p.getMetodo());
        assertEquals("/descargas/", p.getRuta());
        assertEquals("HTTP/1.1", p.getVersion());
        assertEquals("homelab:8080", p.getCabecera("host"));
        assertEquals("websocket", p.getCabecera("UPGRADE"));
        assertNull(p.getCabecera("Origin"));
        assertEquals(2, p.getCabeceras().size());
    }

    @Test
    void juntaLasCabecerasRepetidasYAdmiteSaltosSoloConLf() throws Exception {
        PeticionHttp p = leer("\r\nHEAD / HTTP/1.1\nHost: a\nX-Forwarded-For: 1.1.1.1\nx-forwarded-for: 2.2.2.2\n\n");
        assertEquals("HEAD", p.getMetodo());
        assertEquals("1.1.1.1, 2.2.2.2", p.getCabecera("X-Forwarded-For"));
        // HTTP/1.0 no obliga a llevar Host
        assertEquals("/", leer("GET / HTTP/1.0\r\n\r\n").getRuta());
    }

    @Test
    void traduceLosEscapesDeLaRutaYNoInterpretaNadaMas() throws Exception {
        assertEquals("/a b/ñ", PeticionHttp.ruta("/a%20b/%C3%B1"));
        assertEquals("/descargas/../pom.xml", PeticionHttp.ruta("/descargas/..%2Fpom.xml"));
        assertEquals("//otro/x", PeticionHttp.ruta("//otro/x"));
        assertEquals("/", PeticionHttp.ruta("/?"));
        assertEquals(400, assertThrows(PeticionHttp.Incorrecta.class, () -> PeticionHttp.ruta("/%")).getCodigo());
        assertThrows(PeticionHttp.Incorrecta.class, () -> PeticionHttp.ruta("/%zz"));
        assertThrows(PeticionHttp.Incorrecta.class, () -> PeticionHttp.ruta("/%C3"));   // UTF-8 a medias
        assertThrows(PeticionHttp.Incorrecta.class, () -> PeticionHttp.ruta("http://otro/"));
        assertThrows(PeticionHttp.Incorrecta.class, () -> PeticionHttp.ruta("*"));
    }

    @Test
    void rechazaLasLineasDePeticionRaras() {
        assertEquals(400, codigoDe("GET /\r\n\r\n"));
        assertEquals(400, codigoDe("GET  / HTTP/1.1\r\nHost: a\r\n\r\n"));
        assertEquals(400, codigoDe("get / HTTP/1.1\r\nHost: a\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/2.0\r\nHost: a\r\n\r\n"));
        assertEquals(400, codigoDe("GET x HTTP/1.1\r\nHost: a\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\n\r\n"));   // sin Host
        assertEquals(400, codigoDe("\r\n\r\n\r\nGET / HTTP/1.1\r\nHost: a\r\n\r\n"));   // demasiadas vacías
    }

    @Test
    void rechazaLasCabecerasMalEscritas() {
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\nHost a\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\n: a\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\nHost : a\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\nHost: a\r\n plegada\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\nHost: a\rb\r\n\r\n"));
        assertEquals(400, codigoDe("GET / HTTP/1.1\r\nHost: a\u0000\r\n\r\n"));
    }

    @Test
    void rechazaLasPeticionesDemasiadoGrandes() throws Exception {
        String relleno = "X-Relleno: " + "a".repeat(100) + "\r\n";
        StringBuilder sb = new StringBuilder("GET / HTTP/1.1\r\nHost: a\r\n");
        while (sb.length() <= PeticionHttp.MAXIMO_BYTES) {
            sb.append(relleno);
        }
        assertEquals(400, codigoDe(sb.append("\r\n").toString()));
        // Justo por debajo del límite, sí
        String justa = "GET / HTTP/1.1\r\nHost: a\r\nX: ";
        String fin = "\r\n\r\n";
        String cabe = justa + "b".repeat(PeticionHttp.MAXIMO_BYTES - justa.length() - fin.length()) + fin;
        assertEquals(PeticionHttp.MAXIMO_BYTES, cabe.length());
        assertEquals("/", leer(cabe).getRuta());
    }

    @Test
    void distingueLaConexionVaciaDeLaCortadaAMedias() throws Exception {
        assertNull(leer(""));
        assertThrows(EOFException.class, () -> leer("GET / HT"));
        assertThrows(IOException.class, () -> leer("GET / HTTP/1.1\r\nHost: a\r\n"));
        assertThrows(EOFException.class, () -> leer("\r\n"));
    }
}
