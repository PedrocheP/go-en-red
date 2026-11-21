package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del ClientHandler con sockets de verdad: un ServerSocket en localhost, el socket
 * que acepta (el que usa el ClientHandler) y el socket del otro lado (el "cliente").
 */
class ClientHandlerTest {

    // Atributos
    private final Sala sala = new Sala(new RepositorioMemoria());
    private ServerSocket servidor;
    private Socket ladoCliente;
    private Socket ladoServidor;

    @BeforeEach
    void conectar() throws IOException {
        servidor = new ServerSocket(0);
        ladoCliente = new Socket("localhost", servidor.getLocalPort());
        ladoServidor = servidor.accept();
    }

    @AfterEach
    void cerrar() throws IOException {
        ladoCliente.close();
        ladoServidor.close();
        servidor.close();
    }

    /** Espera, como mucho dos segundos, a que se cumpla una condición. */
    private static boolean esperarA(java.util.function.BooleanSupplier condicion) throws InterruptedException {
        long limite = System.nanoTime() + 2_000_000_000L;
        while (System.nanoTime() < limite) {
            if (condicion.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return condicion.getAsBoolean();
    }

    @Test
    void unClienteQueNoLeeNoBloqueaAQuienLeEnviaYAcabaExpulsado() throws Exception {
        ClientHandler cliente = new ClientHandler(ladoServidor, sala, 8);   // cola de solo 8 mensajes
        cliente.iniciar();
        // El otro lado no lee nunca. Con mensajes grandes se llenan los búferes de la red
        // y luego la cola; antes de la cola, enviar() se habría quedado bloqueado para siempre.
        Mensaje grande = new Mensaje(Comando.CHAT, "ana", "x".repeat(8000));

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 5000 && !cliente.isExpulsadoPorLento(); i++) {
                cliente.enviar(grande);
            }
        });

        assertTrue(cliente.isExpulsadoPorLento(), "No se ha expulsado al cliente que no leía");
        assertTrue(esperarA(() -> !cliente.estaVivo()), "El lector sigue vivo tras la expulsión");
        assertTrue(ladoServidor.isClosed());
    }

    @Test
    void unClienteNormalRecibeLosMensajesEnOrdenYNoSeLeExpulsa() throws Exception {
        ClientHandler cliente = new ClientHandler(ladoServidor, sala);
        cliente.iniciar();
        ladoCliente.setSoTimeout(3000);
        java.io.BufferedReader entrada = new java.io.BufferedReader(new java.io.InputStreamReader(
                ladoCliente.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));

        for (int i = 0; i < 500; i++) {
            cliente.enviar(new Mensaje(Comando.INFO, "mensaje " + i));
        }

        for (int i = 0; i < 500; i++) {
            assertEquals("INFO|mensaje " + i, entrada.readLine());
        }
        assertFalse(cliente.isExpulsadoPorLento());
        assertTrue(cliente.estaVivo());
    }

    @Test
    void unaLineaDemasiadoLargaCierraLaConexion() throws Exception {
        ClientHandler cliente = new ClientHandler(ladoServidor, sala);
        cliente.iniciar();

        byte[] basura = "x".repeat(ClientHandler.LONGITUD_MAXIMA_LINEA + 10)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        ladoCliente.getOutputStream().write(basura);   // sin salto de línea
        ladoCliente.getOutputStream().flush();

        assertTrue(esperarA(() -> !cliente.estaVivo()), "El servidor sigue leyendo una línea sin fin");
        assertTrue(ladoServidor.isClosed());
    }

    @Test
    void unaLineaConUnRetornoDeCarroRecibeUnErrorEnUnaSolaLinea() throws Exception {
        // Por ejemplo, el saludo TLS de un cliente cifrado contra un servidor sin TLS
        ClientHandler cliente = new ClientHandler(ladoServidor, sala);
        cliente.iniciar();

        ladoCliente.getOutputStream().write("HOLA\rADIOS\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ladoCliente.getOutputStream().flush();

        ladoCliente.setSoTimeout(2000);
        java.io.BufferedReader lector = new java.io.BufferedReader(new java.io.InputStreamReader(
                ladoCliente.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
        String respuesta = lector.readLine();
        assertTrue(respuesta.startsWith("ERROR|"), respuesta);
        assertFalse(respuesta.contains("\r"));
    }

    @Test
    void unMensajeConUnSaltoDentroNoSeAtiendeYLaConexionSigue() throws Exception {
        // Un «\r» suelto en un CHAT partiría la línea al reenviarla: el otro leería un mensaje inventado
        ClientHandler cliente = new ClientHandler(ladoServidor, sala);
        cliente.iniciar();

        ladoCliente.getOutputStream().write(("HELLO|" + es.uclm.go.common.protocol.Protocol.VERSION
                + "\nCHAT|hola\rGAME_OVER|NEGRA\nPING\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ladoCliente.getOutputStream().flush();

        ladoCliente.setSoTimeout(2000);
        java.io.BufferedReader lector = new java.io.BufferedReader(new java.io.InputStreamReader(
                ladoCliente.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(lector.readLine().startsWith("HELLO|"));
        assertEquals("ERROR|Mensaje no válido: no puede llevar saltos de línea.", lector.readLine());
        assertEquals("PONG", lector.readLine());
    }

    @Test
    void enviarTrasCerrarNoHaceNada() throws Exception {
        ClientHandler cliente = new ClientHandler(ladoServidor, sala);
        cliente.iniciar();

        cliente.cerrar();
        cliente.enviar(new Mensaje(Comando.PONG));

        assertTrue(esperarA(() -> !cliente.estaVivo()));
        assertFalse(cliente.isExpulsadoPorLento());
    }
}
