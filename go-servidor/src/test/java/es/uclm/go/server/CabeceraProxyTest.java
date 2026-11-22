package es.uclm.go.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La lectura de la cabecera del PROXY protocol (v1 y v2), sobre bytes en memoria. */
class CabeceraProxyTest {

    // Constantes
    private static final byte[] FIRMA_V2 = {
        0x0D, 0x0A, 0x0D, 0x0A, 0x00, 0x0D, 0x0A, 0x51, 0x55, 0x49, 0x54, 0x0A
    };
    /** Lo que viene detrás de la cabecera: el primer byte de un saludo TLS. */
    private static final int DETRAS = 0x16;

    /** Una cabecera v1 de texto, tal cual. */
    static byte[] v1(String texto) {
        return texto.getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Una cabecera v2 como la de un proxy de verdad.
     *
     * @param versionYOrden 0x21 = versión 2, PROXY; 0x20 = versión 2, LOCAL
     * @param familia       0x11 = TCP4, 0x21 = TCP6...
     * @param resto         direcciones, puertos y TLV
     */
    static byte[] v2(int versionYOrden, int familia, byte[] resto) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.writeBytes(FIRMA_V2);
        b.write(versionYOrden);
        b.write(familia);
        b.write(resto.length >> 8);
        b.write(resto.length & 0xFF);
        b.writeBytes(resto);
        return b.toByteArray();
    }

    /** Direcciones y puertos de una cabecera v2 de TCP (IPv4 o IPv6, según la longitud de las IP). */
    static byte[] direcciones(String origen, String destino, int puertoOrigen, int puertoDestino) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.writeBytes(InetAddress.ofLiteral(origen).getAddress());
        b.writeBytes(InetAddress.ofLiteral(destino).getAddress());
        b.write(puertoOrigen >> 8);
        b.write(puertoOrigen & 0xFF);
        b.write(puertoDestino >> 8);
        b.write(puertoDestino & 0xFF);
        return b.toByteArray();
    }

    private static byte[] conDetras(byte[] cabecera) {
        byte[] todo = Arrays.copyOf(cabecera, cabecera.length + 1);
        todo[cabecera.length] = DETRAS;
        return todo;
    }

    /** Lee la cabecera y comprueba que no se ha comido nada de lo que viene detrás. */
    private static Optional<InetAddress> leer(byte[] cabecera) throws IOException {
        InputStream entrada = new ByteArrayInputStream(conDetras(cabecera));
        Optional<InetAddress> ip = CabeceraProxy.leer(entrada);
        assertEquals(DETRAS, entrada.read(), "lo que viene detrás de la cabecera sigue en el flujo");
        return ip;
    }

    private static String ip(byte[] cabecera) throws IOException {
        return leer(cabecera).orElseThrow().getHostAddress();
    }

    private static void rechazada(byte[] cabecera) {
        assertThrows(ProtocolException.class, () -> CabeceraProxy.leer(new ByteArrayInputStream(conDetras(cabecera))));
    }

    @Test
    void laVersion1DaLaIpDeOrigen() throws IOException {
        assertEquals("203.0.113.7", ip(v1("PROXY TCP4 203.0.113.7 172.18.0.2 51234 5000\r\n")));
        assertEquals("2001:db8:0:0:0:0:0:1", ip(v1("PROXY TCP6 2001:db8::1 fd00::2 51234 5000\r\n")));
    }

    @Test
    void laVersion1DeTamanoMaximoSeAceptaYUnByteMasNo() throws IOException {
        String ipv6 = "ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff";
        assertEquals(ipv6, ip(v1("PROXY TCP6 " + ipv6 + " " + ipv6 + " 65535 65535\r\n")));
        // El peor caso de la especificación
        String maxima = "PROXY UNKNOWN " + ipv6 + " " + ipv6 + " 65535 65535\r\n";
        assertEquals(CabeceraProxy.LONGITUD_MAXIMA_V1, maxima.length());
        assertTrue(leer(v1(maxima)).isEmpty());
        rechazada(v1("PROXY UNKNOWN " + ipv6 + " " + ipv6 + " 65535 655350\r\n"));
    }

    @Test
    void laVersion1UnknownNoDaIp() throws IOException {
        assertTrue(leer(v1("PROXY UNKNOWN\r\n")).isEmpty());
        assertTrue(leer(v1("PROXY UNKNOWN ffff::1 ffff::2 1 2\r\n")).isEmpty());
    }

    @Test
    void laVersion2DaLaIpDeOrigen() throws IOException {
        assertEquals("203.0.113.7", ip(v2(0x21, 0x11, direcciones("203.0.113.7", "172.18.0.2", 51234, 5000))));
        assertEquals("2001:db8:0:0:0:0:0:1", ip(v2(0x21, 0x21, direcciones("2001:db8::1", "fd00::2", 1, 5000))));
    }

    @Test
    void laVersion2ConTlvLosSaltaSinComerseLoDeDetras() throws IOException {
        byte[] dir = direcciones("198.51.100.9", "10.0.0.1", 40000, 5000);
        byte[] conTlv = Arrays.copyOf(dir, dir.length + 7);
        conTlv[dir.length] = 0x04;      // PP2_TYPE_NOOP
        conTlv[dir.length + 2] = 4;     // longitud 4
        assertEquals("198.51.100.9", ip(v2(0x21, 0x11, conTlv)));
    }

    @Test
    void laVersion2LocalOSinFamiliaNoDaIp() throws IOException {
        assertTrue(leer(v2(0x20, 0x00, new byte[0])).isEmpty());
        assertTrue(leer(v2(0x20, 0x11, direcciones("203.0.113.7", "10.0.0.1", 1, 2))).isEmpty());
        assertTrue(leer(v2(0x21, 0x00, new byte[0])).isEmpty());
    }

    @Test
    void sinCabeceraSeRechaza() {
        rechazada(v1("HELLO|3\n"));
        rechazada(new byte[]{0x16, 0x03, 0x01});           // un saludo TLS sin cabecera delante
        rechazada(v1("PROXZ TCP4 1.2.3.4 5.6.7.8 1 2\r\n"));
        rechazada(v1("proxy TCP4 1.2.3.4 5.6.7.8 1 2\r\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "PROXY TCP4 evil.example 10.0.0.1 1 2\r\n",          // nombres no: el DNS no se consulta
        "PROXY TCP4 localhost 10.0.0.1 1 2\r\n",
        "PROXY TCP4 1.2.3 10.0.0.1 1 2\r\n",                // formas abreviadas no
        "PROXY TCP4 1.2.3.256 10.0.0.1 1 2\r\n",
        "PROXY TCP4 2001:db8::1 10.0.0.1 1 2\r\n",          // familia que no cuadra
        "PROXY TCP6 1.2.3.4 10.0.0.1 1 2\r\n",
        "PROXY TCP6 [2001:db8::1] fd00::2 1 2\r\n",
        "PROXY TCP6 fe80::1%eth0 fd00::2 1 2\r\n",
        "PROXY TCP4 1.2.3.4 10.0.0.1 65536 2\r\n",          // puertos
        "PROXY TCP4 1.2.3.4 10.0.0.1 -1 2\r\n",
        "PROXY TCP4 1.2.3.4 10.0.0.1 1\r\n",                // faltan o sobran campos
        "PROXY TCP4 1.2.3.4 10.0.0.1 1 2 3\r\n",
        "PROXY TCP4  1.2.3.4 10.0.0.1 1 2\r\n",
        "PROXY UDP4 1.2.3.4 10.0.0.1 1 2\r\n",
        "PROXY TCP4 1.2.3.4 10.0.0.1 1 2\n",                // sin \r
        "PROXY TCP4 1.2.3.4 10.0.0.1 1 2\r\r\n",
        "PROXY TCP4 1.2.3.4\t10.0.0.1 1 2\r\n",
        "PROXY TCP4 1.2.3.4 10.0.0.1 1 2é\r\n",             // fuera del ASCII
    })
    void laVersion1MalFormadaSeRechaza(String cabecera) {
        rechazada(cabecera.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void laVersion1DemasiadoLargaSeRechazaSinLeerSinFin() {
        byte[] larga = v1("PROXY UNKNOWN " + "x".repeat(200) + "\r\n");
        ByteArrayInputStream entrada = new ByteArrayInputStream(larga);
        assertThrows(ProtocolException.class, () -> CabeceraProxy.leer(entrada));
        assertTrue(entrada.available() > 0, "deja de leer al pasar del máximo");
    }

    @Test
    void laVersion2MalFormadaSeRechaza() {
        byte[] dir = direcciones("203.0.113.7", "10.0.0.1", 1, 2);
        byte[] firmaMala = v2(0x21, 0x11, dir);
        firmaMala[11] = 0x0B;
        rechazada(firmaMala);
        rechazada(v2(0x11, 0x11, dir));                          // versión 1 en una cabecera binaria
        rechazada(v2(0x31, 0x11, dir));                          // versión 3
        rechazada(v2(0x22, 0x11, dir));                          // orden desconocida
        rechazada(v2(0x21, 0x12, dir));                          // UDP
        rechazada(v2(0x21, 0x31, new byte[216]));                // socket de UNIX
        rechazada(v2(0x21, 0x11, Arrays.copyOf(dir, 11)));       // longitud corta para IPv4
        rechazada(v2(0x21, 0x21, dir));                          // IPv6 con sitio solo para IPv4
    }

    @Test
    void laVersion2DemasiadoGrandeSeRechazaSinLeerElCuerpo() {
        assertThrows(ProtocolException.class, () -> CabeceraProxy.leer(new ByteArrayInputStream(
                v2(0x21, 0x11, new byte[CabeceraProxy.LONGITUD_MAXIMA_V2 + 1]))));
        // Solo la parte fija, con una longitud de 64 KiB: se rechaza sin esperar a que lleguen
        byte[] fija = Arrays.copyOf(v2(0x21, 0x11, new byte[0]), 16);
        fija[14] = (byte) 0xFF;
        fija[15] = (byte) 0xFF;
        assertThrows(ProtocolException.class, () -> CabeceraProxy.leer(new ByteArrayInputStream(fija)));
    }

    @Test
    void laCabeceraCortadaAMediasNoSeAcepta() {
        byte[] v1 = v1("PROXY TCP4 203.0.113.7 10.0.0.1 1 2\r\n");
        byte[] v2 = v2(0x21, 0x11, direcciones("203.0.113.7", "10.0.0.1", 1, 2));
        for (byte[] entera : new byte[][]{v1, v2}) {
            for (int corte = 1; corte < entera.length; corte++) {
                byte[] cortada = Arrays.copyOf(entera, corte);
                assertThrows(EOFException.class, () -> CabeceraProxy.leer(new ByteArrayInputStream(cortada)),
                        "cortada en el byte " + corte);
            }
        }
        assertThrows(EOFException.class, () -> CabeceraProxy.leer(new ByteArrayInputStream(new byte[0])));
    }
}
