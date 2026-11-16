package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * El cliente vuelve a entrar solo cuando se corta la conexión. Son pruebas de principio a fin:
 * un servidor de verdad en localhost y las ventanas reales del cliente (sin mostrarlas).
 */
class ReconexionTest {

    /** Un jugador conectado: su cliente y su sala. */
    private static final class Jugador {
        private ClienteGo cliente;
        private SalaFrame sala;
    }

    /** Pantalla que apunta todo lo que le pasa, para mirar el orden. */
    private static final class PantallaEspia implements PantallaCliente {
        private final List<String> sucesos = new ArrayList<>();   // solo se toca en el hilo de Swing
        private final AtomicBoolean dentro = new AtomicBoolean();

        @Override
        public void recibir(Mensaje mensaje) {
            sucesos.add(mensaje.getComando().name());
            if (mensaje.getComando() == Comando.LOGIN_OK) {
                dentro.set(true);
            }
        }

        @Override
        public void conexionPerdida() {
            sucesos.add("perdida");
        }

        @Override
        public void reconectando() {
            sucesos.add("reconectando");
        }

        @Override
        public void reconectado() {
            sucesos.add("reconectado");
        }
    }

    // Atributos
    private final RepositorioMemoria repositorio = new RepositorioMemoria();
    private GoServer servidor;
    private final List<ClienteGo> clientes = new ArrayList<>();
    private final List<SalaFrame> salas = new ArrayList<>();

    @BeforeEach
    void arrancar() throws Exception {
        servidor = new GoServer(0, repositorio);
        servidor.iniciar();
    }

    @AfterEach
    void parar() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (SalaFrame sala : salas) {
                sala.getPartida().ifPresent(PartidaRedFrame::dispose);
                sala.dispose();
            }
        });
        clientes.forEach(ClienteGo::cerrar);
        servidor.detener();
    }

    /** Conecta y entra con una pantalla espía; reintenta reconectar enseguida y durante plazoMs. */
    private ClienteGo entrar(String nombre, PantallaEspia pantalla, long plazoMs) throws Exception {
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        ClienteGo cliente = new ClienteGo(conexion, nombre, "1234", "localhost", servidor.getPuerto(), pantalla);
        cliente.setTiemposReconexion(plazoMs, 50);
        clientes.add(cliente);
        cliente.enviar(new Mensaje(Comando.LOGIN, nombre, "1234"));
        esperarEnSwing(pantalla.dentro::get);
        return cliente;
    }

    /** Conecta, entra y abre la sala de verdad (sin modo automático). */
    private Jugador entrarConSala(String nombre) throws Exception {
        Jugador j = new Jugador();
        j.cliente = entrar(nombre, new PantallaEspia(), 10_000);
        SwingUtilities.invokeAndWait(() -> {
            j.sala = new SalaFrame(j.cliente);
            j.cliente.setPantalla(j.sala);
            salas.add(j.sala);
        });
        return j;
    }

    /** Espera (como mucho 8 s) a que se cumpla la condición, mirándola en el hilo de Swing. */
    private static void esperarEnSwing(BooleanSupplier condicion) throws Exception {
        long limite = System.currentTimeMillis() + 8000;
        boolean[] cumplida = {false};
        while (!cumplida[0] && System.currentTimeMillis() < limite) {
            SwingUtilities.invokeAndWait(() -> cumplida[0] = condicion.getAsBoolean());
            Thread.sleep(20);
        }
        assertTrue(cumplida[0], "No se cumplió la condición a tiempo");
    }

    @Test
    void siSeCortaLaConexionVuelveAEntrarSoloYLaPantallaSeEnteraEnOrden() throws Exception {
        PantallaEspia pantalla = new PantallaEspia();
        ClienteGo cliente = entrar("ana", pantalla, 10_000);
        Conexion primera = cliente.getConexion();
        esperarEnSwing(() -> pantalla.sucesos.contains("GAMES"));
        SwingUtilities.invokeAndWait(pantalla.sucesos::clear);

        primera.terminar();   // se cae la red

        esperarEnSwing(() -> pantalla.sucesos.contains("GAMES"));
        SwingUtilities.invokeAndWait(() -> {
            // Primero el aviso, luego la vuelta y solo después los mensajes de la conexión nueva;
            // el LOGIN_OK de la vuelta no llega a la pantalla
            assertEquals(List.of("reconectando", "reconectado", "PLAYERS", "GAMES"), pantalla.sucesos);
        });
        assertNotSame(primera, cliente.getConexion());
        assertEquals(List.of("ana"), servidor.getSala().getNombresConectados());
    }

    @Test
    void siElServidorNoVuelveSeAcabaElPlazoYSeAvisaDeLaPerdida() throws Exception {
        PantallaEspia pantalla = new PantallaEspia();
        entrar("ana", pantalla, 400);

        servidor.detener();

        esperarEnSwing(() -> pantalla.sucesos.contains("perdida"));
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(pantalla.sucesos.indexOf("reconectando") < pantalla.sucesos.indexOf("perdida"));
            assertFalse(pantalla.sucesos.contains("reconectado"));
        });
    }

    @Test
    void siCerramosNosotrosNoSeIntentaReconectar() throws Exception {
        PantallaEspia pantalla = new PantallaEspia();
        ClienteGo cliente = entrar("ana", pantalla, 10_000);

        cliente.cerrar();
        Thread.sleep(300);

        SwingUtilities.invokeAndWait(() -> {
            assertFalse(pantalla.sucesos.contains("reconectando"));
            assertFalse(pantalla.sucesos.contains("perdida"));
        });
    }

    @Test
    void sinContrasenaNoSeReconectaYSeAvisaDeLaPerdidaComoAntes() throws Exception {
        PantallaEspia pantalla = new PantallaEspia();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        ClienteGo cliente = new ClienteGo(conexion, "ana", "localhost", servidor.getPuerto(), pantalla);
        clientes.add(cliente);
        cliente.enviar(new Mensaje(Comando.LOGIN, "ana", "1234"));
        esperarEnSwing(pantalla.dentro::get);

        conexion.terminar();

        esperarEnSwing(() -> pantalla.sucesos.contains("perdida"));
        SwingUtilities.invokeAndWait(() -> assertFalse(pantalla.sucesos.contains("reconectando")));
    }

    @Test
    void unJugadorAlQueSeLeCortaLaConexionRecuperaSuPartidaYSigueJugando() throws Exception {
        Jugador ana = entrarConSala("ana");
        Jugador luis = entrarConSala("luis");
        ana.cliente.enviar(new Mensaje(Comando.CREATE, "9", "7.5", Piedra.NEGRA.name(), "600", "30", "3"));
        esperarEnSwing(() -> !servidor.getSala().getPartidas().isEmpty());
        luis.cliente.enviar(new Mensaje(Comando.JOIN, "1"));
        esperarEnSwing(() -> ana.sala.getPartida().isPresent() && luis.sala.getPartida().isPresent());
        ana.cliente.enviar(new Mensaje(Comando.MOVE, "4", "4"));
        esperarEnSwing(() -> luis.sala.getPartida().orElseThrow().getEstado().getNumeroJugada() == 1);
        PartidaRedFrame[] ventanaVieja = new PartidaRedFrame[1];
        SwingUtilities.invokeAndWait(() -> ventanaVieja[0] = luis.sala.getPartida().orElseThrow());

        luis.cliente.getConexion().terminar();   // a luis se le cae la red en mitad de la partida

        // Vuelve a entrar solo, y la sala le abre otra ventana con la partida al día
        esperarEnSwing(() -> luis.sala.getPartida().filter(p -> p != ventanaVieja[0]).isPresent());
        esperarEnSwing(() -> luis.sala.getPartida().orElseThrow().getEstado().getNumeroJugada() == 1);
        SwingUtilities.invokeAndWait(() -> {
            PartidaRedFrame nueva = luis.sala.getPartida().orElseThrow();
            assertFalse(ventanaVieja[0].isDisplayable(), "La ventana vieja sigue abierta");
            assertEquals(Piedra.BLANCA, nueva.getMiColor());
            assertEquals(Piedra.NEGRA, nueva.getEstado().getTablero().get(new Point(4, 4)));
            assertTrue(nueva.getReloj().getControl().tieneLimite());
            assertEquals(Piedra.BLANCA, nueva.getReloj().getEnMarcha());   // le toca, y su reloj corre
        });

        luis.cliente.enviar(new Mensaje(Comando.MOVE, "2", "2"));   // y la partida sigue
        esperarEnSwing(() -> ana.sala.getPartida().orElseThrow().getEstado().getNumeroJugada() == 2);
        assertEquals(1, servidor.getSala().getPartidas().size());
        assertTrue(repositorio.getPartidas().isEmpty());   // nadie ha perdido por desconexión
    }
}
