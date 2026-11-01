package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de la conexión del cliente contra un servidor de verdad en localhost. */
class ConexionTest {

    // Atributos
    private GoServer servidor;

    @BeforeEach
    void arrancarServidor() throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.iniciar();
    }

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    @Test
    void conectaEntraYElHiloLectorRecibeLasRespuestas() throws Exception {
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        OyenteDePrueba oyente = new OyenteDePrueba();
        conexion.empezarALeer(oyente);

        conexion.enviar(new Mensaje(Comando.LOGIN, "ana", "1234"));

        assertEquals("LOGIN_OK|ana", oyente.esperar("LOGIN_"));
        assertEquals("PLAYERS|ana,SALA", oyente.esperar("PLAYERS|"));
        conexion.cerrar();
    }

    @Test
    void siElServidorSeDetieneSeAvisaDeLaConexionPerdida() throws Exception {
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        OyenteDePrueba oyente = new OyenteDePrueba();
        conexion.empezarALeer(oyente);

        servidor.detener();

        assertTrue(oyente.conexionPerdidaAvisada(3000));
    }

    @Test
    void siCerramosNosotrosNoSeAvisaYElServidorNosQuita() throws Exception {
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        OyenteDePrueba oyente = new OyenteDePrueba();
        conexion.empezarALeer(oyente);
        conexion.enviar(new Mensaje(Comando.LOGIN, "ana", "1234"));
        oyente.esperar("LOGIN_OK");

        conexion.cerrar();

        assertFalse(oyente.conexionPerdidaAvisada(300));
        long limite = System.currentTimeMillis() + 3000;
        while (!servidor.getSala().getNombresConectados().isEmpty() && System.currentTimeMillis() < limite) {
            Thread.sleep(20);
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void conectarAUnPuertoSinServidorLanzaIOException() throws IOException {
        int puertoLibre;
        try (ServerSocket temporal = new ServerSocket(0)) {
            puertoLibre = temporal.getLocalPort();   // un puerto que, al cerrarlo, queda sin nadie escuchando
        }

        assertThrows(IOException.class, () -> Conexion.abrir("localhost", puertoLibre));
    }
}
