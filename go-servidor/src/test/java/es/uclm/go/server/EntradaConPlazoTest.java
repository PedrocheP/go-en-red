package es.uclm.go.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** El plazo total de lectura, con un socket de verdad en localhost. */
class EntradaConPlazoTest {

    // Atributos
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

    @Test
    void leeLoQueLlegaATiempoSinLeerDeMas() throws IOException {
        ladoCliente.getOutputStream().write(new byte[]{1, 2, 3});
        EntradaConPlazo entrada = new EntradaConPlazo(ladoServidor, 2000);

        assertEquals(1, entrada.read());
        byte[] dos = new byte[1];
        assertEquals(1, entrada.read(dos, 0, 1));
        assertEquals(2, dos[0]);
        assertEquals(3, ladoServidor.getInputStream().read(), "el resto sigue en el socket");
    }

    @Test
    void unByteCadaPocoNoAlargaElPlazo() throws Exception {
        EntradaConPlazo entrada = new EntradaConPlazo(ladoServidor, 300);
        OutputStream salida = ladoCliente.getOutputStream();
        long inicio = System.nanoTime();

        assertThrows(SocketTimeoutException.class, () -> {
            while (true) {
                salida.write('x');
                salida.flush();
                entrada.read();
                Thread.sleep(50);
            }
        });
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(ms >= 250 && ms < 2000, "se corta al acabar el plazo total (" + ms + " ms)");
    }

    @Test
    void sinPlazoUsaElTiempoDeEsperaDelSocket() throws Exception {
        EntradaConPlazo entrada = new EntradaConPlazo(ladoServidor, 1);
        entrada.quitarPlazo();
        ladoServidor.setSoTimeout(2000);
        Thread.sleep(20);   // el plazo ya ha pasado
        ladoCliente.getOutputStream().write(7);

        assertEquals(7, entrada.read());
    }
}
