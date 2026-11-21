package es.uclm.go.server;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de las tramas del WebSocket, en memoria: lo que "envía el navegador" se prepara byte a
 * byte y lo que escribe el canal se compara con lo que dice el RFC 6455.
 */
class CanalWebSocketTest {

    // Constantes
    private static final int TEXTO = 0x1;
    private static final int BINARIO = 0x2;
    private static final int CONTINUACION = 0x0;
    private static final int CIERRE = 0x8;
    private static final int PING = 0x9;
    private static final int PONG = 0xA;
    private static final byte[] MASCARA = {0x37, (byte) 0xfa, 0x21, 0x3d};   // la del ejemplo del RFC
    private static final int LONGITUD_MAXIMA = ClientHandler.LONGITUD_MAXIMA_LINEA;

    // Atributos
    private final ByteArrayOutputStream enviado = new ByteArrayOutputStream();
    private final AtomicInteger avisos = new AtomicInteger();
    private final AtomicInteger cierres = new AtomicInteger();

    /** Un canal que lee lo que se le dé y escribe en {@link #enviado}. */
    private CanalWebSocket canal(byte[]... tramas) {
        ByteArrayOutputStream entrada = new ByteArrayOutputStream();
        for (byte[] t : tramas) {
            entrada.writeBytes(t);
        }
        CanalWebSocket c = new CanalWebSocket(new ByteArrayInputStream(entrada.toByteArray()), enviado,
                cierres::incrementAndGet, "10.0.0.1", "WebSocket de prueba", LONGITUD_MAXIMA);
        c.setAvisoAlEscritor(avisos::incrementAndGet);
        return c;
    }

    /** Una trama como las que envía un navegador: con máscara (salvo que se pida lo contrario). */
    private static byte[] trama(boolean fin, int operacion, byte[] datos, boolean conMascara) {
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        t.write((fin ? 0x80 : 0) | operacion);
        escribirLongitud(t, conMascara ? 0x80 : 0, datos.length);
        if (conMascara) {
            t.writeBytes(MASCARA);
            for (int i = 0; i < datos.length; i++) {
                t.write(datos[i] ^ MASCARA[i % 4]);
            }
        } else {
            t.writeBytes(datos);
        }
        return t.toByteArray();
    }

    private static byte[] trama(boolean fin, int operacion, String texto) {
        return trama(fin, operacion, texto.getBytes(StandardCharsets.UTF_8), true);
    }

    private static void escribirLongitud(ByteArrayOutputStream t, int bitMascara, long longitud) {
        if (longitud < 126) {
            t.write(bitMascara | (int) longitud);
        } else if (longitud <= 0xFFFF) {
            t.write(bitMascara | 126);
            t.write((int) (longitud >> 8));
            t.write((int) longitud);
        } else {
            t.write(bitMascara | 127);
            for (int i = 7; i >= 0; i--) {
                t.write((int) (longitud >> (8 * i)));
            }
        }
    }

    /** Solo la cabecera de una trama con máscara que dice llevar tantos bytes (sin enviarlos). */
    private static byte[] cabecera(int operacion, long longitud) {
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        t.write(0x80 | operacion);
        escribirLongitud(t, 0x80, longitud);
        return t.toByteArray();
    }

    private static byte[] cierre(int codigo, String motivo) {
        byte[] texto = motivo.getBytes(StandardCharsets.UTF_8);
        byte[] cuerpo = new byte[2 + texto.length];
        cuerpo[0] = (byte) (codigo >> 8);
        cuerpo[1] = (byte) codigo;
        System.arraycopy(texto, 0, cuerpo, 2, texto.length);
        return cuerpo;
    }

    /** Comprueba que lo enviado es una sola trama de cierre y devuelve su código. */
    private int codigoDelCierreEnviado() {
        byte[] b = enviado.toByteArray();
        assertTrue(b.length >= 4, "No se ha enviado ningún cierre");
        assertEquals(0x88, b[0] & 0xFF);
        assertEquals(b.length - 2, b[1]);   // nada más detrás del cierre
        assertTrue(new String(b, 4, b.length - 4, StandardCharsets.UTF_8).length() > 0, "Cierre sin motivo");
        return (b[2] & 0xFF) << 8 | b[3] & 0xFF;
    }

    /** Comprueba que el canal rechaza lo recibido con ese código de cierre (y que lo envía). */
    private void rechaza(int codigo, byte[]... tramas) throws IOException {
        CanalWebSocket c = canal(tramas);
        IOException e = assertThrows(IOException.class, () -> {
            while (c.leerLinea() != null) {
                // se lee lo que valga hasta llegar a lo que no
            }
        });
        assertTrue(e.getMessage().contains(String.valueOf(codigo)), e.getMessage());
        assertTrue(c.quedanEncargos());
        c.atenderEncargos();
        assertFalse(c.quedanEncargos());
        assertEquals(codigo, codigoDelCierreEnviado());
    }

    @Test
    void leeElEjemploDelRfcYEscribeLaRespuestaSinMascara() throws IOException {
        // RFC 6455, 5.7: «Hello» enmascarado en una sola trama
        byte[] hola = {(byte) 0x81, (byte) 0x85, 0x37, (byte) 0xfa, 0x21, 0x3d, 0x7f, (byte) 0x9f, 0x4d, 0x51, 0x58};
        CanalWebSocket c = canal(hola);
        assertEquals("Hello", c.leerLinea());
        assertNull(c.leerLinea());   // se acaba la conexión sin cerrar el WebSocket
        assertFalse(c.quedanEncargos());

        c.escribirLinea("Hello");
        c.vaciar();
        assertArrayEquals(new byte[]{(byte) 0x81, 0x05, 0x48, 0x65, 0x6c, 0x6c, 0x6f}, enviado.toByteArray());
        assertEquals("10.0.0.1", c.getDireccion());
        assertEquals("WebSocket de prueba", c.getOrigen());
    }

    @Test
    void escribeLaLongitudEnSuFormaMasCorta() throws IOException {
        int[][] casos = {{125, 2}, {126, 4}, {65535, 4}, {65536, 10}};
        for (int[] caso : casos) {
            enviado.reset();
            CanalWebSocket c = canal();
            c.escribirLinea("a".repeat(caso[0]));
            byte[] b = enviado.toByteArray();
            assertEquals(caso[0] + caso[1], b.length, "longitud " + caso[0]);
            assertEquals(0x81, b[0] & 0xFF);
            if (caso[0] == 125) {
                assertEquals(125, b[1]);
            } else if (caso[1] == 4) {
                assertEquals(126, b[1]);
                assertEquals(caso[0], (b[2] & 0xFF) << 8 | b[3] & 0xFF);
            } else {
                assertEquals(127, b[1]);
                assertArrayEquals(new byte[]{0, 0, 0, 0, 0, 1, 0, 0}, Arrays.copyOfRange(b, 2, 10));
            }
        }
    }

    @Test
    void leeLongitudesDeSieteYDeDieciseisBits() throws IOException {
        String corto = "x".repeat(125);
        String medio = "y".repeat(126);
        String largo = "ñ".repeat(LONGITUD_MAXIMA);   // 8192 bytes y 4096 caracteres: justo el máximo
        CanalWebSocket c = canal(trama(true, TEXTO, corto), trama(true, TEXTO, medio), trama(true, TEXTO, largo));
        assertEquals(corto, c.leerLinea());
        assertEquals(medio, c.leerLinea());
        assertEquals(largo, c.leerLinea());
    }

    @Test
    void juntaLosFragmentosAunqueUnCaracterQuedePartidoYHayaUnPingPorMedio() throws IOException {
        byte[] texto = "MOVE|ñandú".getBytes(StandardCharsets.UTF_8);
        int corte = "MOVE|".length() + 1;   // entre los dos bytes de la «ñ»
        CanalWebSocket c = canal(
                trama(false, TEXTO, Arrays.copyOfRange(texto, 0, corte), true),
                trama(true, PING, "hola".getBytes(StandardCharsets.UTF_8), true),
                trama(false, CONTINUACION, Arrays.copyOfRange(texto, corte, corte + 2), true),
                trama(true, CONTINUACION, Arrays.copyOfRange(texto, corte + 2, texto.length), true),
                trama(true, TEXTO, "PING"));
        assertEquals("MOVE|ñandú", c.leerLinea());
        assertEquals("PING", c.leerLinea());
        assertEquals(1, avisos.get());
        assertEquals(0, enviado.size());   // el pong no lo escribe el lector, sino el escritor
        c.atenderEncargos();
        assertArrayEquals(new byte[]{(byte) 0x8A, 4, 'h', 'o', 'l', 'a'}, enviado.toByteArray());
    }

    @Test
    void conVariosPingsSeguidosSoloContestaAlUltimo() throws IOException {
        CanalWebSocket c = canal(
                trama(true, PING, "uno"),
                trama(true, PING, "dos"),
                trama(true, PONG, "nadie lo ha pedido"),
                trama(true, TEXTO, "PING"));
        assertEquals("PING", c.leerLinea());
        assertEquals(1, avisos.get());   // el escritor ya estaba avisado del primero
        c.atenderEncargos();
        assertArrayEquals(new byte[]{(byte) 0x8A, 3, 'd', 'o', 's'}, enviado.toByteArray());
        c.atenderEncargos();   // sin nada pendiente no escribe nada
        assertEquals(5, enviado.size());
    }

    @Test
    void alCierreDelClienteContestaConSuCodigoYYaNoEnviaNadaMas() throws IOException {
        CanalWebSocket c = canal(trama(true, CIERRE, cierre(1001, "me voy"), true), trama(true, TEXTO, "BYE"));
        c.escribirLinea("CHAT|ana|antes");
        assertNull(c.leerLinea());
        assertTrue(c.quedanEncargos());
        assertEquals(1, avisos.get());
        c.atenderEncargos();
        assertFalse(c.quedanEncargos());
        c.escribirLinea("CHAT|ana|después");
        byte[] b = enviado.toByteArray();
        int antes = 2 + "CHAT|ana|antes".length();
        assertArrayEquals(new byte[]{(byte) 0x88, 2, 0x03, (byte) 0xE9}, Arrays.copyOfRange(b, antes, b.length));
        c.cerrar();
        c.cerrar();
        assertEquals(2, cierres.get());
    }

    @Test
    void alDespedirseElServidorEnviaUnCierreNormalSalvoQueYaHubieraOtro() throws IOException {
        CanalWebSocket c = canal(trama(true, TEXTO, "BYE"));
        assertEquals("BYE", c.leerLinea());
        c.despedirse();
        assertTrue(c.quedanEncargos());
        assertEquals(1, avisos.get());
        c.atenderEncargos();
        assertArrayEquals(new byte[]{(byte) 0x88, 2, 0x03, (byte) 0xE8}, enviado.toByteArray());

        enviado.reset();
        CanalWebSocket otro = canal(trama(true, CIERRE, cierre(1001, ""), true));
        assertNull(otro.leerLinea());
        otro.despedirse();   // ya contesta al del cliente: no pide otro
        otro.atenderEncargos();
        assertArrayEquals(new byte[]{(byte) 0x88, 2, 0x03, (byte) 0xE9}, enviado.toByteArray());
    }

    @Test
    void unCierreSinCodigoSeContestaSinCodigo() throws IOException {
        CanalWebSocket c = canal(trama(true, CIERRE, new byte[0], true));
        assertNull(c.leerLinea());
        c.atenderEncargos();
        assertArrayEquals(new byte[]{(byte) 0x88, 0}, enviado.toByteArray());
    }

    @Test
    void rechazaLosMensajesBinariosYLasTramasSinMascara() throws IOException {
        rechaza(CanalWebSocket.CIERRE_NO_ADMITIDO, trama(true, BINARIO, new byte[]{1, 2, 3}, true));
        enviado.reset();
        rechaza(CanalWebSocket.CIERRE_PROTOCOLO, trama(true, TEXTO, "HELLO|2".getBytes(StandardCharsets.UTF_8), false));
    }

    @Test
    void rechazaLasTramasMalHechas() throws IOException {
        int protocolo = CanalWebSocket.CIERRE_PROTOCOLO;
        byte[] conReservado = trama(true, TEXTO, "a");
        conReservado[0] |= 0x40;
        rechaza(protocolo, conReservado);
        enviado.reset();
        rechaza(protocolo, trama(true, CONTINUACION, "sin empezar"));
        enviado.reset();
        rechaza(protocolo, trama(false, TEXTO, "uno"), trama(true, TEXTO, "otro sin acabar el primero"));
        enviado.reset();
        rechaza(protocolo, trama(true, 0x3, "tipo reservado"));
        enviado.reset();
        rechaza(protocolo, trama(true, 0xB, "control reservado"));
        enviado.reset();
        rechaza(protocolo, trama(false, PING, "ping partido"));
        enviado.reset();
        rechaza(protocolo, trama(true, PING, "p".repeat(126)));
        enviado.reset();
        rechaza(protocolo, trama(true, CIERRE, new byte[]{0x03}, true));   // un solo byte de código
        enviado.reset();
        rechaza(protocolo, trama(true, CIERRE, cierre(1005, ""), true));   // reservado: no se envía nunca
        enviado.reset();
        byte[] imposible = {(byte) 0x81, (byte) 0xFF, (byte) 0x80, 0, 0, 0, 0, 0, 0, 0};   // bit alto de 64
        rechaza(protocolo, imposible);
    }

    @Test
    void rechazaLosMensajesDemasiadoGrandesSinLeerlos() throws IOException {
        int grande = CanalWebSocket.CIERRE_DEMASIADO_GRANDE;
        rechaza(grande, cabecera(TEXTO, 65535));
        enviado.reset();
        rechaza(grande, cabecera(TEXTO, 65536));
        enviado.reset();
        rechaza(grande, cabecera(TEXTO, CanalWebSocket.MAXIMO_MENSAJE_BYTES + 1L));
        enviado.reset();
        // Por fragmentos: cada uno cabe, pero juntos no
        String mitad = "a".repeat(CanalWebSocket.MAXIMO_MENSAJE_BYTES / 2);
        rechaza(grande, trama(false, TEXTO, mitad), trama(false, CONTINUACION, mitad), trama(true, CONTINUACION, "a"));
        enviado.reset();
        // Una continuación que dice traer casi 2^63 bytes: sumada a lo que ya había no debe desbordarse
        rechaza(grande, trama(false, TEXTO, "a"), cabecera(CONTINUACION, Long.MAX_VALUE));
        enviado.reset();
        // En bytes cabe, pero tiene más caracteres que una línea del protocolo
        rechaza(grande, trama(true, TEXTO, "a".repeat(LONGITUD_MAXIMA + 1)));
    }

    @Test
    void rechazaElTextoQueNoEsUtf8() throws IOException {
        int invalido = CanalWebSocket.CIERRE_TEXTO_INVALIDO;
        rechaza(invalido, trama(true, TEXTO, new byte[]{'a', (byte) 0xC3}, true));   // «ñ» a medias
        enviado.reset();
        rechaza(invalido, trama(true, TEXTO, new byte[]{(byte) 0xED, (byte) 0xA0, (byte) 0x80}, true));   // suplente
        enviado.reset();
        byte[] motivoRoto = cierre(1000, "x");
        motivoRoto[2] = (byte) 0xFF;
        rechaza(invalido, trama(true, CIERRE, motivoRoto, true));
    }

    @Test
    void siSeCortaAMitadDeUnaTramaOUnMensajeEsUnError() {
        byte[] completa = trama(true, TEXTO, "HELLO|2");
        assertThrows(EOFException.class, () -> canal(Arrays.copyOf(completa, 5)).leerLinea());
        assertThrows(EOFException.class, () -> canal(new byte[]{(byte) 0x81}).leerLinea());
        assertThrows(EOFException.class, () -> canal(trama(false, TEXTO, "a medias")).leerLinea());
    }

    @Test
    void soloCuentaElPrimerCierreYElMotivoQueNoCabeSeQuita() throws IOException {
        CanalWebSocket c = canal(trama(true, BINARIO, new byte[]{1}, true));
        assertThrows(IOException.class, c::leerLinea);
        assertThrows(IOException.class, c::leerLinea);   // otro fallo: ya no pide otro cierre
        assertEquals(1, avisos.get());
        c.atenderEncargos();
        c.atenderEncargos();
        assertEquals(CanalWebSocket.CIERRE_NO_ADMITIDO, codigoDelCierreEnviado());   // uno solo
        byte[] cuerpo = CanalWebSocket.cuerpoDeCierre(1000, "ñ".repeat(100));
        assertArrayEquals(new byte[]{0x03, (byte) 0xE8}, cuerpo);
        assertEquals(2 + 3, CanalWebSocket.cuerpoDeCierre(1000, "fin").length);
    }

    @Test
    void sabeQueCodigosDeCierrePuedeEnviarUnCliente() {
        assertTrue(CanalWebSocket.codigoValido(1000));
        assertTrue(CanalWebSocket.codigoValido(1003));
        assertTrue(CanalWebSocket.codigoValido(1007));
        assertTrue(CanalWebSocket.codigoValido(1014));
        assertTrue(CanalWebSocket.codigoValido(3000));
        assertTrue(CanalWebSocket.codigoValido(4999));
        assertFalse(CanalWebSocket.codigoValido(999));
        assertFalse(CanalWebSocket.codigoValido(1004));
        assertFalse(CanalWebSocket.codigoValido(1005));
        assertFalse(CanalWebSocket.codigoValido(1006));
        assertFalse(CanalWebSocket.codigoValido(1015));
        assertFalse(CanalWebSocket.codigoValido(2999));
        assertFalse(CanalWebSocket.codigoValido(5000));
    }
}
