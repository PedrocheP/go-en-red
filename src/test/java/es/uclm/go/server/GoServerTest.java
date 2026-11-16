package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.RepositorioMemoria;
import es.uclm.go.common.protocol.Protocol;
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
                assertEquals("START|1|9|7.5|ana|luis|NEGRA|0|0|0", ana.esperar("START|"));
                assertEquals("START|1|9|7.5|ana|luis|BLANCA|0|0|0", luis.esperar("START|"));

                ana.enviar("MOVE|2|6");
                assertEquals("MOVED|NEGRA|2|6", luis.esperar("MOVED|"));
            }   // aquí se cierra la conexión de luis, como si cerrara la ventana de golpe

            assertEquals("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0", ana.esperar("GAME_OVER|"));
            assertEquals("PLAYERS|ana,SALA", ana.esperar("PLAYERS|"));
        }
    }

    @Test
    void unClienteCalladoEsExpulsadoYSuRivalGanaPorDesconexion() throws Exception {
        servidor.detener();
        servidor = new GoServer(0, repo, 400);   // aguanta solo 400 ms de silencio
        servidor.iniciar();

        try (ClienteDePrueba ana = new ClienteDePrueba(servidor.getPuerto());
             ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
            // ana envía PING cada 100 ms, como haría un cliente de verdad; luis se queda mudo
            Thread latido = new Thread(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        ana.enviar("PING");
                        Thread.sleep(100);
                    }
                } catch (InterruptedException e) {
                    // fin del test
                }
            });
            latido.setDaemon(true);
            latido.start();
            try {
                ana.enviar("LOGIN|ana|1234");
                ana.esperar("LOGIN_OK");
                ana.enviar("CREATE|9|7.5|NEGRA");
                ana.esperar("INFO|Partida 1");
                luis.enviar("LOGIN|luis|5678");
                luis.esperar("LOGIN_OK");
                luis.enviar("JOIN|1");
                ana.esperar("START|");

                // luis no envía nada más: a los 400 ms el servidor lo da por perdido
                assertEquals("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0", ana.esperar("GAME_OVER|"));
                assertTrue(luis.conexionCerrada());

                // ana, que sí hace PING, sigue conectada
                ana.enviar("STATS");
                assertEquals("STATS|1|1|0|0|1216", ana.esperar("STATS|"));   // +16 de Elo por ganar
            } finally {
                latido.interrupt();
            }
        }
    }

    @Test
    void elServidorContestaAlSaludoConSuVersion() throws IOException {
        try (ClienteDePrueba cliente = new ClienteDePrueba(servidor.getPuerto(), false)) {
            cliente.enviar("PING");                       // el latido se admite antes del saludo
            assertEquals("PONG", cliente.esperar("PONG"));

            cliente.enviar("HELLO|" + Protocol.VERSION);
            assertEquals("HELLO|" + Protocol.VERSION + "|RELOJ", cliente.esperar("HELLO"));

            cliente.enviar("HELLO|" + Protocol.VERSION);  // saludar dos veces no rompe nada
            cliente.esperar("ERROR|");
            cliente.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", cliente.esperar("LOGIN_"));
        }
    }

    @Test
    void unClienteAntiguoQueNoSaludaRecibeElMotivoYSeLeDesconecta() throws IOException {
        try (ClienteDePrueba antiguo = new ClienteDePrueba(servidor.getPuerto(), false)) {
            antiguo.enviar("LOGIN|ana|1234");

            // LOGIN_ERROR y no ERROR: es lo que el cliente de la versión 1 enseña en su ventana
            assertTrue(antiguo.esperar("LOGIN_ERROR|").contains("versión"));
            assertTrue(antiguo.conexionCerrada());
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void conOtraVersionDelProtocoloSeExplicaYSeDesconecta() throws IOException {
        try (ClienteDePrueba viejo = new ClienteDePrueba(servidor.getPuerto(), false)) {
            viejo.enviar("HELLO|1");
            assertTrue(viejo.esperar("ERROR|").contains("Descarga"));
            assertTrue(viejo.conexionCerrada());
        }
        try (ClienteDePrueba futuro = new ClienteDePrueba(servidor.getPuerto(), false)) {
            futuro.enviar("HELLO|" + (Protocol.VERSION + 1));
            assertTrue(futuro.esperar("ERROR|").contains("sin actualizar"));
            assertTrue(futuro.conexionCerrada());
        }
        try (ClienteDePrueba raro = new ClienteDePrueba(servidor.getPuerto(), false)) {
            raro.enviar("HELLO|dos");
            raro.esperar("ERROR|");
            assertTrue(raro.conexionCerrada());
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
            assertTrue(servidor.getSala().getPlanificador().estaCerrado());   // y anula las tareas programadas
        }
    }

    @Test
    void trasUnaPartidaSePuedenPedirElHistorialYLaRepeticion() throws IOException {
        try (ClienteDePrueba ana = new ClienteDePrueba(servidor.getPuerto());
             ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
            ana.enviar("LOGIN|ana|1234");
            ana.esperar("LOGIN_OK");
            luis.enviar("LOGIN|luis|5678");
            luis.esperar("LOGIN_OK");
            ana.enviar("CREATE|9|7.5|NEGRA");
            ana.esperar("INFO|Partida 1");
            luis.enviar("JOIN|1");
            luis.esperar("START|");
            ana.esperar("START|");
            ana.enviar("MOVE|4|4");
            luis.esperar("MOVED|");
            luis.enviar("RESIGN");
            ana.esperar("GAME_OVER|");

            ana.enviar("HISTORY");
            Mensaje historial = Mensaje.parsear(ana.esperar("HISTORY|"));
            PartidaHistorial fila = PartidaHistorial.desdeElemento(historial.getLista(0).get(0));
            assertEquals("luis", fila.getRival());

            ana.enviar("REPLAY|" + fila.getId());
            Repeticion r = Repeticion.desdeMensaje(Mensaje.parsear(ana.esperar("REPLAY|")));
            assertEquals(2, r.getMovimientos().size());   // la jugada de ana y el abandono de luis
            assertEquals("luis", r.getBlancas());
        }
    }
}