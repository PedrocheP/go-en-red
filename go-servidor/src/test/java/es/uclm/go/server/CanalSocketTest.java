package es.uclm.go.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.SequenceInputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas del canal de líneas sobre un socket TCP de verdad, en localhost. */
class CanalSocketTest {

    // Atributos
    private ServerSocket servidor;
    private Socket ladoCliente;
    private Socket ladoServidor;

    @BeforeEach
    void conectar() throws IOException {
        servidor = new ServerSocket(0);
        ladoCliente = new Socket("localhost", servidor.getLocalPort());
        ladoServidor = servidor.accept();
        ladoCliente.setSoTimeout(3000);
        ladoServidor.setSoTimeout(3000);
    }

    @AfterEach
    void cerrar() throws IOException {
        ladoCliente.close();
        ladoServidor.close();
        servidor.close();
    }

    private CanalSocket canal(int maximo) throws IOException {
        return new CanalSocket(ladoServidor, ladoServidor.getInputStream(), maximo);
    }

    private void escribirDesdeElCliente(String texto) throws IOException {
        OutputStream salida = ladoCliente.getOutputStream();
        salida.write(texto.getBytes(StandardCharsets.UTF_8));
        salida.flush();
    }

    @Test
    void leeLineasEnUtf8ConCualquierSaltoYAcabaEnNull() throws IOException {
        CanalSocket canal = canal(100);
        escribirDesdeElCliente("LOGIN|Íñigo|contraseña\r\nPING\n");
        ladoCliente.shutdownOutput();

        assertEquals("LOGIN|Íñigo|contraseña", canal.leerLinea());
        assertEquals("PING", canal.leerLinea());
        assertNull(canal.leerLinea());
    }

    @Test
    void unaLineaDemasiadoLargaHaceFallarLaLectura() throws IOException {
        CanalSocket canal = canal(5);
        escribirDesdeElCliente("123456\n");

        assertThrows(IOException.class, canal::leerLinea);
    }

    @Test
    void leeTambienElByteQueYaSeHabiaLeidoDelante() throws IOException {
        escribirDesdeElCliente("ELLO|2\n");
        CanalSocket canal = new CanalSocket(ladoServidor, new SequenceInputStream(
                new ByteArrayInputStream(new byte[]{'H'}), ladoServidor.getInputStream()), 100);

        assertEquals("HELLO|2", canal.leerLinea());
    }

    @Test
    void lasLineasEscritasLleganConSaltoAlVaciar() throws IOException {
        CanalSocket canal = canal(100);
        BufferedReader entrada = new BufferedReader(
                new InputStreamReader(ladoCliente.getInputStream(), StandardCharsets.UTF_8));

        canal.escribirLinea("INFO|¡hola!");
        canal.escribirLinea("PONG");
        canal.vaciar();

        assertEquals("INFO|¡hola!", entrada.readLine());
        assertEquals("PONG", entrada.readLine());
    }

    @Test
    void cerrarCierraElSocketYSePuedeRepetir() throws IOException {
        CanalSocket canal = canal(100);

        canal.cerrar();
        canal.cerrar();

        assertTrue(ladoServidor.isClosed());
        assertThrows(IOException.class, canal::leerLinea);
        assertEquals(-1, ladoCliente.getInputStream().read());   // el otro lado ve el final
    }

    @Test
    void daLaDireccionYElOrigenDelCliente() throws IOException {
        CanalSocket canal = canal(100);

        assertEquals(ladoServidor.getInetAddress().getHostAddress(), canal.getDireccion());
        assertTrue(canal.getOrigen().endsWith(":" + ladoCliente.getLocalPort()), canal.getOrigen());
    }

    @Test
    void conLaDireccionQueDiceElProxyLaUsaYElOrigenEnsenaLasDos() throws IOException {
        CanalSocket canal = new CanalSocket(ladoServidor, ladoServidor.getInputStream(), "203.0.113.7", 100);

        assertEquals("203.0.113.7", canal.getDireccion());
        assertTrue(canal.getOrigen().startsWith("203.0.113.7 (vía "), canal.getOrigen());
        assertTrue(canal.getOrigen().endsWith(":" + ladoCliente.getLocalPort() + ")"), canal.getOrigen());
    }

    @Test
    void noTieneNadaPropioQueEnviar() throws IOException {
        CanalSocket canal = canal(100);
        boolean[] avisado = {false};

        canal.setAvisoAlEscritor(() -> avisado[0] = true);
        canal.atenderEncargos();

        assertFalse(canal.quedanEncargos());
        assertFalse(avisado[0]);
    }
}
