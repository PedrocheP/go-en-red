package es.uclm.go.server;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas del saludo del WebSocket: qué peticiones se aceptan y de quién es la conexión. */
class SaludoWebSocketTest {

    // Constantes
    private static final String CLAVE = "dGhlIHNhbXBsZSBub25jZQ==";
    private static final String BIEN = "GET /ws HTTP/1.1\r\nHost: homelab.ts.net\r\nUpgrade: WebSocket\r\n"
            + "Connection: Upgrade\r\nSec-WebSocket-Key: " + CLAVE + "\r\nSec-WebSocket-Version: 13\r\n";

    private static PeticionHttp peticion(String texto) throws Exception {
        return PeticionHttp.leer(new ByteArrayInputStream((texto + "\r\n").getBytes(StandardCharsets.ISO_8859_1)));
    }

    private static int codigo(String texto) throws Exception {
        SaludoWebSocket.Rechazo r = SaludoWebSocket.comprobar(peticion(texto));
        return r == null ? 101 : r.codigo();
    }

    @Test
    void aceptaElSaludoDeUnNavegadorYCalculaLaRespuestaDelRfc() throws Exception {
        assertNull(SaludoWebSocket.comprobar(peticion(BIEN)));
        assertNull(SaludoWebSocket.comprobar(peticion(BIEN + "Origin: https://homelab.ts.net\r\n")));
        assertNull(SaludoWebSocket.comprobar(peticion(BIEN + "Origin: https://HOMELAB.ts.net\r\n")));
        assertEquals(403, codigo(BIEN + "Origin: https://homelab.ts.net:8443\r\n"));   // otro puerto, otra web
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", SaludoWebSocket.aceptacion(CLAVE));
        String respuesta = new String(SaludoWebSocket.respuesta(CLAVE), StandardCharsets.ISO_8859_1);
        assertTrue(respuesta.startsWith("HTTP/1.1 101 Switching Protocols\r\n"));
        assertTrue(respuesta.endsWith("Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo=\r\n\r\n"));
    }

    @Test
    void rechazaCadaCosaQueFaltaOEstaMal() throws Exception {
        assertEquals(405, codigo(BIEN.replace("GET", "POST")));
        assertEquals(400, codigo(BIEN.replace("HTTP/1.1", "HTTP/1.0")));
        assertEquals(426, codigo(BIEN.replace("Upgrade: WebSocket\r\n", "")));
        assertEquals(426, codigo(BIEN.replace("Connection: Upgrade", "Connection: keep-alive")));
        assertEquals(426, codigo(BIEN.replace("Sec-WebSocket-Version: 13", "Sec-WebSocket-Version: 8")));
        assertEquals("13", SaludoWebSocket.comprobar(peticion(BIEN.replace("13", "7")))
                .cabeceras().get("Sec-WebSocket-Version"));
        assertEquals(400, codigo(BIEN.replace("Sec-WebSocket-Key: " + CLAVE + "\r\n", "")));
        assertEquals(400, codigo(BIEN + "Sec-WebSocket-Key: " + CLAVE + "\r\n"));   // repetida
        assertEquals(403, codigo(BIEN + "Origin: https://otra.example\r\n"));
        assertEquals(403, codigo(BIEN + "Origin: https://homelab.ts.net.otra.example\r\n"));
    }

    @Test
    void laClaveTieneQueSerBase64DeDieciseisBytes() {
        assertTrue(SaludoWebSocket.claveValida(CLAVE));
        assertFalse(SaludoWebSocket.claveValida(null));
        assertFalse(SaludoWebSocket.claveValida(""));
        assertFalse(SaludoWebSocket.claveValida("aG9sYQ=="));   // «hola»: solo 4 bytes
        assertFalse(SaludoWebSocket.claveValida("esto no es base64!!!!!=="));
        assertFalse(SaludoWebSocket.claveValida(CLAVE + ", " + CLAVE));
    }

    @Test
    void buscaLosTokensEnListasSinDistinguirMayusculas() {
        assertTrue(SaludoWebSocket.contieneToken("keep-alive, Upgrade", "upgrade"));
        assertTrue(SaludoWebSocket.contieneToken("WEBSOCKET", "websocket"));
        assertFalse(SaludoWebSocket.contieneToken("upgrades", "upgrade"));
        assertFalse(SaludoWebSocket.contieneToken(null, "upgrade"));
    }

    @Test
    void elOrigenTieneQueSerUnaWebDelMismoHost() {
        assertTrue(SaludoWebSocket.origenPermitido(null, "homelab.ts.net"));   // no es un navegador
        assertTrue(SaludoWebSocket.origenPermitido("http://localhost:8080", "localhost:8080"));
        assertTrue(SaludoWebSocket.origenPermitido("http://[::1]:8080", "[::1]:8080"));
        assertFalse(SaludoWebSocket.origenPermitido("http://localhost:8080", null));
        assertFalse(SaludoWebSocket.origenPermitido("null", "localhost"));
        assertFalse(SaludoWebSocket.origenPermitido("file:///tmp/a.html", "localhost"));
        assertFalse(SaludoWebSocket.origenPermitido("chrome-extension://abc", "abc"));
        assertFalse(SaludoWebSocket.origenPermitido("http://a b", "a"));
        assertFalse(SaludoWebSocket.origenPermitido("http://localhost, http://evil", "localhost"));
    }

    @Test
    void elOrigenTieneQueSerDelMismoPuerto() {
        // Detrás de Funnel: ni el Origin ni el Host llevan el puerto (el 443 de https)
        assertTrue(SaludoWebSocket.origenPermitido("https://homelab.ts.net", "homelab.ts.net"));
        assertTrue(SaludoWebSocket.origenPermitido("https://homelab.ts.net:443", "homelab.ts.net"));
        assertTrue(SaludoWebSocket.origenPermitido("http://homelab", "homelab:80"));
        // Otra página del mismo host en otro puerto no puede usar la conexión
        assertFalse(SaludoWebSocket.origenPermitido("https://homelab.ts.net:8443", "homelab.ts.net"));
        assertFalse(SaludoWebSocket.origenPermitido("http://localhost:3000", "localhost:8080"));
        assertFalse(SaludoWebSocket.origenPermitido("https://127.0.0.1", "127.0.0.1:8080"));
        assertFalse(SaludoWebSocket.origenPermitido("http://[::1]:3000", "[::1]:8080"));
        assertFalse(SaludoWebSocket.origenPermitido("http://localhost:8080", "localhost:no"));
    }

    @Test
    void leeElPuertoDeLaCabeceraHost() {
        assertEquals(8080, SaludoWebSocket.puertoDelHost("localhost:8080"));
        assertEquals(8080, SaludoWebSocket.puertoDelHost("[::1]:8080"));
        assertEquals(-1, SaludoWebSocket.puertoDelHost("homelab.ts.net"));
        assertEquals(-1, SaludoWebSocket.puertoDelHost("[::1]"));
        assertEquals(-1, SaludoWebSocket.puertoDelHost("::1"));
        assertEquals(-1, SaludoWebSocket.puertoDelHost("a:99999"));
        assertEquals(-1, SaludoWebSocket.puertoDelHost("a:"));
    }

    @Test
    void soloHaceCasoAXForwardedForSiLaConexionVieneDelProxy() {
        InetAddress bucle = InetAddress.ofLiteral("127.0.0.1");
        InetAddress docker = InetAddress.ofLiteral("172.18.0.1");
        InetAddress casa = InetAddress.ofLiteral("192.168.1.34");
        InetAddress fuera = InetAddress.ofLiteral("203.0.113.9");
        InetAddress tailscale = InetAddress.ofLiteral("100.88.198.73");
        assertEquals("203.0.113.7", SaludoWebSocket.direccionDelJugador(bucle, "203.0.113.7"));
        assertEquals("203.0.113.7", SaludoWebSocket.direccionDelJugador(docker, "10.9.9.9, 203.0.113.7"));
        assertEquals("203.0.113.7", SaludoWebSocket.direccionDelJugador(casa, " 203.0.113.7:5555 "));
        assertEquals("2001:db8:0:0:0:0:0:1", SaludoWebSocket.direccionDelJugador(bucle, "[2001:db8::1]:443"));
        assertEquals("2001:db8:0:0:0:0:0:1", SaludoWebSocket.direccionDelJugador(bucle, "2001:db8::1"));
        // Desde fuera, la cabecera la podría inventar cualquiera
        assertEquals("203.0.113.9", SaludoWebSocket.direccionDelJugador(fuera, "1.1.1.1"));
        assertEquals("100.88.198.73", SaludoWebSocket.direccionDelJugador(tailscale, "1.1.1.1"));
        // Sin cabecera o con algo que no es una IP (nunca se pregunta al DNS), la del socket
        assertEquals("127.0.0.1", SaludoWebSocket.direccionDelJugador(bucle, null));
        assertEquals("127.0.0.1", SaludoWebSocket.direccionDelJugador(bucle, "localhost"));
        assertEquals("127.0.0.1", SaludoWebSocket.direccionDelJugador(bucle, "unknown"));
        assertEquals("127.0.0.1", SaludoWebSocket.direccionDelJugador(bucle, "[2001:db8::1"));
        assertEquals("127.0.0.1", SaludoWebSocket.direccionDelJugador(bucle, ""));
    }

    @Test
    void sabeQueDireccionesSonDelProxy() {
        assertTrue(SaludoWebSocket.esDelProxy(InetAddress.ofLiteral("::1")));
        assertTrue(SaludoWebSocket.esDelProxy(InetAddress.ofLiteral("10.1.2.3")));
        assertFalse(SaludoWebSocket.esDelProxy(InetAddress.ofLiteral("fd7a:115c:a1e0::1")));   // Tailscale
        assertFalse(SaludoWebSocket.esDelProxy(InetAddress.ofLiteral("2001:db8::1")));
        assertFalse(SaludoWebSocket.esDelProxy(InetAddress.ofLiteral("8.8.8.8")));
        assertNull(SaludoWebSocket.literal("homelab"));
    }
}
