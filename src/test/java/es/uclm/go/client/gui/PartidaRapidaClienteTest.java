package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.common.model.Piedra;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La partida rápida y la revancha desde las ventanas del cliente, contra un servidor de verdad. */
class PartidaRapidaClienteTest {

    /** Pantalla mientras se hace login: solo apunta si ha llegado LOGIN_OK. */
    private static final class PantallaLogin implements PantallaCliente {
        private final AtomicBoolean dentro = new AtomicBoolean();

        @Override
        public void recibir(Mensaje mensaje) {
            if (mensaje.getComando() == Comando.LOGIN_OK) {
                dentro.set(true);
            }
        }

        @Override
        public void conexionPerdida() { }
    }

    // Atributos
    private GoServer servidor;
    private final List<ClienteGo> clientes = new ArrayList<>();
    private final List<SalaFrame> salas = new ArrayList<>();

    @BeforeEach
    void arrancar() throws Exception {
        servidor = new GoServer(0, new RepositorioMemoria());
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

    /** Conecta, entra y abre la sala (sin mostrarla). */
    private SalaFrame entrar(String nombre) throws Exception {
        PantallaLogin login = new PantallaLogin();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        ClienteGo cliente = new ClienteGo(conexion, nombre, "localhost", servidor.getPuerto(), login);
        clientes.add(cliente);
        cliente.enviar(new Mensaje(Comando.LOGIN, nombre, "1234"));
        esperarEnSwing(login.dentro::get);
        SalaFrame[] sala = new SalaFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            sala[0] = new SalaFrame(cliente);
            cliente.setPantalla(sala[0]);
            salas.add(sala[0]);
        });
        return sala[0];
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
    void dosJugadoresQuePulsanPartidaRapidaAcabanJugandoEntreSi() throws Exception {
        SalaFrame ana = entrar("ana");
        SalaFrame luis = entrar("luis");

        SwingUtilities.invokeAndWait(ana::pulsarPartidaRapida);
        SwingUtilities.invokeAndWait(() -> assertTrue(ana.isBuscandoRival()));
        SwingUtilities.invokeAndWait(luis::pulsarPartidaRapida);

        esperarEnSwing(() -> ana.getPartida().isPresent() && luis.getPartida().isPresent());
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(ana.isBuscandoRival());
            assertFalse(luis.isBuscandoRival());
            assertNotEquals(ana.getPartida().orElseThrow().getMiColor(), luis.getPartida().orElseThrow().getMiColor());
        });
    }

    @Test
    void cancelarLaBusquedaDejaElBotonComoEstabaYNoEmpareja() throws Exception {
        SalaFrame ana = entrar("ana");
        SalaFrame luis = entrar("luis");

        SwingUtilities.invokeAndWait(ana::pulsarPartidaRapida);
        SwingUtilities.invokeAndWait(ana::pulsarPartidaRapida);   // se lo piensa mejor
        SwingUtilities.invokeAndWait(() -> assertFalse(ana.isBuscandoRival()));
        SwingUtilities.invokeAndWait(luis::pulsarPartidaRapida);
        Thread.sleep(400);

        SwingUtilities.invokeAndWait(() -> assertFalse(ana.getPartida().isPresent()));
        assertTrue(servidor.getSala().getPartidas().isEmpty());
    }

    @Test
    void alPedirLosDosLaRevanchaSeAbreOtraPartidaConLosColoresCambiados() throws Exception {
        SalaFrame ana = entrar("ana");
        SalaFrame luis = entrar("luis");
        clientes.get(0).enviar(new Mensaje(Comando.CREATE, "9", "7.5", Piedra.NEGRA.name()));
        esperarEnSwing(() -> !servidor.getSala().getPartidas().isEmpty());
        clientes.get(1).enviar(new Mensaje(Comando.JOIN, "1"));
        esperarEnSwing(() -> ana.getPartida().isPresent() && luis.getPartida().isPresent());
        PartidaRedFrame[] primera = new PartidaRedFrame[1];
        SwingUtilities.invokeAndWait(() -> primera[0] = ana.getPartida().orElseThrow());
        clientes.get(1).enviar(new Mensaje(Comando.RESIGN));
        esperarEnSwing(() -> servidor.getSala().getPartidas().isEmpty());

        clientes.get(0).enviar(new Mensaje(Comando.REMATCH));
        clientes.get(1).enviar(new Mensaje(Comando.REMATCH));

        esperarEnSwing(() -> ana.getPartida().filter(p -> p != primera[0]).isPresent());
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(primera[0].isDisplayable(), "La ventana de la primera partida sigue abierta");
            assertEquals(Piedra.BLANCA, ana.getPartida().orElseThrow().getMiColor());   // antes llevaba negras
        });
    }
}
