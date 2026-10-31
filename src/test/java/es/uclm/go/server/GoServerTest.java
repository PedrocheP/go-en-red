package es.uclm.go.server;

import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas con sockets de verdad: un servidor en localhost y clientes que se conectan a él. */
class GoServerTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private GoServer servidor;

    @BeforeEach
    void arrancarServidor() throws IOException {
        servidor = new GoServer(0, repo);   // 0: un puerto libre cualquiera
        servidor.iniciar();
    }

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    @Test
    void dosClientesJueganYUnoSeDesconecta() throws IOException {
        try (ClienteDePrueba ana = new ClienteDePrueba(servidor.getPuerto())) {
            ana.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", ana.esperar("LOGIN_"));

            try (ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
                luis.enviar("LOGIN|luis|5678");
                assertEquals("LOGIN_OK|luis", luis.esperar("LOGIN_"));

                ana.enviar("CREATE|9|7.5|NEGRA");
                ana.esperar("INFO|Partida 1");
                luis.enviar("JOIN|1");
                assertEquals("START|1|9|7.5|ana|luis|NEGRA", ana.esperar("START|"));
                assertEquals("START|1|9|7.5|ana|luis|BLANCA", luis.esperar("START|"));

                ana.enviar("MOVE|2|6");
                assertEquals("MOVED|NEGRA|2|6", luis.esperar("MOVED|"));
            }   // aquí se cierra la conexión de luis, como si cerrara la ventana de golpe

            assertEquals("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0", ana.esperar("GAME_OVER|"));
            assertEquals("PLAYERS|ana,SALA", ana.esperar("PLAYERS|"));
        }
    }

    @Test
    void antesDeEntrarSoloSeAdmiteLogin() throws IOException {
        try (ClienteDePrueba cliente = new ClienteDePrueba(servidor.getPuerto())) {
            cliente.enviar("CREATE|9|7.5|NEGRA");
            assertTrue(cliente.esperar("ERROR|").contains("Primero"));

            cliente.enviar("PING");
            assertEquals("PONG", cliente.esperar("PONG"));
        }
    }

    @Test
    void unaLineaMalFormadaDaErrorPeroLaConexionSigue() throws IOException {
        try (ClienteDePrueba cliente = new ClienteDePrueba(servidor.getPuerto())) {
            cliente.enviar("LOGIN|ana|1234");
            cliente.esperar("LOGIN_OK");

            cliente.enviar("SALTAR|3");
            cliente.esperar("ERROR|");
            cliente.enviar("MOVE|tres");
            cliente.esperar("ERROR|");

            cliente.enviar("PING");
            assertEquals("PONG", cliente.esperar("PONG"));
        }
    }

    @Test
    void conLaContrasenaIncorrectaSePuedeVolverAIntentar() throws IOException {
        repo.login("ana", "1234");   // ana ya estaba registrada

        try (ClienteDePrueba cliente = new ClienteDePrueba(servidor.getPuerto())) {
            cliente.enviar("LOGIN|ana|mala");
            cliente.esperar("LOGIN_ERROR|");
            cliente.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", cliente.esperar("LOGIN_"));
        }
    }

    @Test
    void detenerElServidorCierraLasConexiones() throws IOException {
        try (ClienteDePrueba cliente = new ClienteDePrueba(servidor.getPuerto())) {
            cliente.enviar("LOGIN|ana|1234");
            cliente.esperar("LOGIN_OK");

            servidor.detener();

            assertTrue(cliente.conexionCerrada());
        }
    }
}