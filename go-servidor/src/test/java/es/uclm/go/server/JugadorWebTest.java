package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de extremo a extremo de los jugadores que entran por el WebSocket de la página web (como
 * lo hará el navegador): con sockets de verdad, un {@link GoServer} y su {@link ServidorWeb}, y el
 * cliente WebSocket del JDK. Un jugador web es un cliente más de la Sala: juega con los de
 * escritorio y con los bots, vuelve si se le corta y cuenta para el máximo de conexiones.
 */
class JugadorWebTest {

    // Constantes
    /** Lo más que se espera a que la sala saque a los que se han ido (con la máquina cargada tarda más). */
    private static final long ESPERA_SALA_VACIA_MS = 5000;

    // Atributos
    @TempDir
    Path carpeta;
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private GoServer servidor;
    private ServidorWeb web;

    @BeforeEach
    void arrancar() throws IOException {
        arrancar(GoServer.MAXIMO_CONEXIONES);
    }

    private void arrancar(int maximoConexiones) throws IOException {
        servidor = new GoServer(0, repo);
        servidor.setMaximoConexiones(maximoConexiones);
        servidor.iniciar();
        web = new ServidorWeb(0, carpeta, servidor.getPuerto(), servidor);
        web.iniciar();
    }

    @AfterEach
    void parar() {
        web.detener();
        servidor.detener();
    }

    /** Un jugador web que ya ha saludado y entrado con su nombre. */
    private ClienteWebDePrueba entrarPorLaWeb(String nombre, String contrasena) throws Exception {
        ClienteWebDePrueba c = new ClienteWebDePrueba(web.getPuerto());
        c.esperar("HELLO|");
        c.enviar("LOGIN|" + nombre + "|" + contrasena);
        assertEquals("LOGIN_OK|" + nombre, c.esperar("LOGIN_"));
        return c;
    }

    @Test
    void unJugadorWebJuegaContraUnoDeEscritorioEnLaMismaSala() throws Exception {
        try (ClienteWebDePrueba ana = new ClienteWebDePrueba(web.getPuerto());
             ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
            assertEquals("HELLO|" + Protocol.VERSION + "|RELOJ,RECONEXION,REVANCHA,HANDICAP,RETO,RAPIDA,DESHACER",
                    ana.esperar("HELLO|"));
            ana.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", ana.esperar("LOGIN_"));
            luis.enviar("LOGIN|luis|5678");
            luis.esperar("LOGIN_OK");

            ana.enviar("CREATE|9|7.5|NEGRA");
            ana.esperar("INFO|Partida 1");
            luis.enviar("JOIN|1");
            assertEquals("START|1|9|7.5|ana|luis|NEGRA|0|0|0|0", ana.esperar("START|"));
            luis.esperar("START|");
            ana.enviar("MOVE|2|6");
            assertEquals("MOVED|NEGRA|2|6", luis.esperar("MOVED|"));
            luis.enviar("MOVE|6|2");
            assertEquals("MOVED|BLANCA|6|2", ana.esperar("MOVED|BLANCA"));   // antes le llega la suya

            // Un mensaje en varios fragmentos, con letras que ocupan dos bytes
            ana.enviarEnTrozos("CHAT|ho", "la, ", "ñandú");
            assertEquals("CHAT|ana|hola, ñandú", luis.esperar("CHAT|"));
            // Con un salto de línea dentro no se reenvía: partiría la línea del otro jugador
            ana.enviar("CHAT|uno\nGAME_OVER|NEGRA|ABANDONO|0.0|0.0");
            assertTrue(ana.esperar("ERROR|").contains("saltos de línea"));
            ana.enviar("PING");
            assertEquals("PONG", ana.esperar("PONG"));   // y la conexión sigue

            ana.enviar("BYE");   // cierra la pestaña a propósito: pierde ya
            assertEquals("GAME_OVER|BLANCA|DESCONEXION|0.0|0.0", luis.esperar("GAME_OVER|"));
            assertEquals(CanalWebSocket.CIERRE_NORMAL, ana.esperarCierre());
        }
    }

    @Test
    void unJugadorWebJuegaContraUnBot() throws Exception {
        assertEquals(4, servidor.anadirBots());
        try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
            ana.enviar("CHALLENGE|IA·Fácil|9|7.5|NEGRA");
            assertEquals("START|1|9|7.5|ana|IA·Fácil|NEGRA|0|0|0|0", ana.esperar("START|"));
            ana.enviar("MOVE|4|4");
            assertEquals("MOVED|NEGRA|4|4", ana.esperar("MOVED|NEGRA"));
            assertTrue(ana.esperar("MOVED|BLANCA|").matches("MOVED\\|BLANCA\\|\\d\\|\\d"));
        }
    }

    @Test
    void siSeLeCortaLaConexionVuelveAEntrarYSigueLaPartida() throws Exception {
        try (ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
            luis.enviar("LOGIN|luis|5678");
            luis.esperar("LOGIN_OK");
            try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
                ana.enviar("CREATE|9|7.5|NEGRA|600|30|3");
                ana.esperar("INFO|Partida 1");
                luis.enviar("JOIN|1");
                ana.esperar("START|");
                ana.enviar("MOVE|2|6");
                luis.esperar("MOVED|");
                ana.cortar();   // se va la red (o el móvil apaga la pantalla), sin cerrar el WebSocket
            }
            assertEquals("AWAY|NEGRA|" + Protocol.PLAZO_RECONEXION_S, luis.esperar("AWAY|"));

            try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
                assertEquals("START|1|9|7.5|ana|luis|NEGRA|600|30|3|0", ana.esperar("START|"));
                assertEquals("MOVED|NEGRA|2|6", ana.esperar("MOVED|"));
                assertEquals("BACK|NEGRA", luis.esperar("BACK|"));
                luis.enviar("MOVE|6|2");
                assertEquals("MOVED|BLANCA|6|2", ana.esperar("MOVED|BLANCA"));
            }
        }
    }

    @Test
    void losJugadoresWebCuentanParaElMaximoDeConexiones() throws Exception {
        servidor.detener();
        web.detener();
        arrancar(1);
        try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
            try (ClienteDePrueba luis = new ClienteDePrueba(servidor.getPuerto())) {
                assertEquals("ERROR|El servidor está lleno. Inténtalo más tarde.", luis.esperar("ERROR|"));
                assertTrue(luis.conexionCerrada());
            }
            try (ClienteWebDePrueba eva = new ClienteWebDePrueba(web.getPuerto(), false, Map.of())) {
                assertEquals("ERROR|El servidor está lleno. Inténtalo más tarde.", eva.esperar("ERROR|"));
                assertEquals(CanalWebSocket.CIERRE_REINTENTAR, eva.esperarCierre());
            }
            ana.enviar("PING");
            assertEquals("PONG", ana.esperar("PONG"));   // la que ya estaba sigue atendida
        }
    }

    /**
     * Espera a que la sala se quede vacía. Hace falta esperar: el lector de cada jugador lo saca de la sala
     * al ver cortada su conexión, y con la máquina cargada (JaCoCo, la CI) puede tardar más que el segundo
     * que detener() le espera, aunque el cliente ya haya visto el cierre.
     */
    private void esperarSalaVacia() throws InterruptedException {
        long limite = System.nanoTime() + ESPERA_SALA_VACIA_MS * 1_000_000L;
        while (!servidor.getSala().getNombresConectados().isEmpty() && System.nanoTime() < limite) {
            Thread.sleep(20);
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty(), "Sigue en la sala");
    }

    @Test
    void detenerElServidorCierraTambienLosWebSocket() throws Exception {
        try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
            servidor.detener();
            ana.esperarCierre();
            esperarSalaVacia();
        }
    }

    @Test
    void contestaALosPingsYAlCierreDelWebSocket() throws Exception {
        try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
            assertEquals("¿sigues ahí?", ana.ping("¿sigues ahí?"));
            assertEquals(CanalWebSocket.CIERRE_NORMAL, ana.cerrarBien());
        }
        // Cerrar el WebSocket es como cortarse (no como BYE): la sala la saca enseguida igualmente
        esperarSalaVacia();
    }

    @Test
    void unMensajeDemasiadoLargoCierraConMilNueve() throws Exception {
        try (ClienteWebDePrueba ana = entrarPorLaWeb("ana", "1234")) {
            ana.enviar("CHAT|" + "a".repeat(ClientHandler.LONGITUD_MAXIMA_LINEA));
            assertEquals(CanalWebSocket.CIERRE_DEMASIADO_GRANDE, ana.esperarCierre());
        }
    }

    @Test
    void conUnaVersionAntiguaSeExplicaYSeCierraBien() throws Exception {
        try (ClienteWebDePrueba viejo = new ClienteWebDePrueba(web.getPuerto(), false, Map.of())) {
            viejo.enviar("HELLO|1");
            assertTrue(viejo.esperar("ERROR|").contains("Descarga"));
            assertEquals(CanalWebSocket.CIERRE_NORMAL, viejo.esperarCierre());
        }
    }

    @Test
    void lasContrasenasIncorrectasSeCuentanPorLaIpQueDiceElProxy() throws Exception {
        repo.login("ana", "1234");   // ana ya tiene cuenta
        Map<String, String> desdeUnaCasa = Map.of("X-Forwarded-For", "203.0.113.7");
        try (ClienteWebDePrueba intruso = new ClienteWebDePrueba(web.getPuerto(), true, desdeUnaCasa)) {
            for (int i = 0; i < 5; i++) {
                intruso.enviar("LOGIN|ana|mala" + i);
                assertTrue(intruso.esperar("LOGIN_ERROR|").contains("ontraseña"));
            }
            intruso.enviar("LOGIN|ana|1234");
            assertTrue(intruso.esperar("LOGIN_ERROR|").contains("Demasiadas"));   // bloqueada esa IP
        }
        // Desde otra casa, a través del mismo proxy (la misma IP de socket), se puede entrar
        Map<String, String> desdeOtra = Map.of("X-Forwarded-For", "198.51.100.1, 203.0.113.8");
        try (ClienteWebDePrueba ana = new ClienteWebDePrueba(web.getPuerto(), true, desdeOtra)) {
            ana.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", ana.esperar("LOGIN_"));
        }
    }
}
