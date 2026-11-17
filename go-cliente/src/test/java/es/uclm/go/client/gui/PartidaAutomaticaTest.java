package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.client.NivelIA;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Una partida entera entre dos clientes en modo automático (nivel Fácil, sin pausa), a través
 * de un servidor de verdad: las dos IAs juegan, marcan las muertas, aceptan y la partida acaba
 * por puntos. Abre ventanas, así que necesita un entorno gráfico.
 */
class PartidaAutomaticaTest {

    // Atributos
    private GoServer servidor;
    private RepositorioMemoria repositorio;
    private Jugador ana;
    private Jugador luis;

    /** Un cliente conectado con su sala. */
    private static final class Jugador {
        private ClienteGo cliente;
        private SalaFrame sala;
    }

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

    @BeforeEach
    void arrancar() throws Exception {
        repositorio = new RepositorioMemoria();
        servidor = new GoServer(0, repositorio);
        servidor.iniciar();
        ana = conectar("ana");
        luis = conectar("luis");
    }

    @AfterEach
    void parar() throws Exception {
        for (Jugador j : List.of(ana, luis)) {
            SwingUtilities.invokeAndWait(() -> {
                j.sala.getPartida().ifPresent(PartidaRedFrame::dispose);
                j.sala.dispose();
            });
            j.cliente.cerrar();
        }
        servidor.detener();
    }

    @Test
    void dosIAsJueganUnaPartidaEnteraYAcabaPorPuntos() throws Exception {
        ana.cliente.enviar(new Mensaje(Comando.CREATE, "9", "7.5", Piedra.NEGRA.name()));
        // luis se une en cuanto exista la partida (la primera del servidor es la 1)
        long limite = System.currentTimeMillis() + 5000;
        boolean[] unido = {false};
        while (!unido[0] && System.currentTimeMillis() < limite) {
            luis.cliente.enviar(new Mensaje(Comando.JOIN, "1"));
            Thread.sleep(300);
            SwingUtilities.invokeAndWait(() -> unido[0] = luis.sala.getPartida().isPresent());
        }
        assertTrue(unido[0], "luis no ha podido unirse");

        esperarEnSwing(120_000, () -> terminada(ana) && terminada(luis));

        SwingUtilities.invokeAndWait(() -> {
            PartidaRedFrame negras = ana.sala.getPartida().orElseThrow();
            PartidaRedFrame blancas = luis.sala.getPartida().orElseThrow();
            assertTrue(negras.isAutomatico() && blancas.isAutomatico(), "Alguna IA ha fallado y se ha desactivado");
            assertEquals(negras.getEstado().getGanador(), blancas.getEstado().getGanador());
        });
        List<PartidaTerminada> partidas = repositorio.getPartidas();
        assertEquals(1, partidas.size());
        assertEquals(Protocol.MOTIVO_PUNTOS, partidas.get(0).getMotivo());
        assertTrue(partidas.get(0).getMovimientos().size() > 20, "Partida demasiado corta");
    }

    // Metodos
    /** Conecta, hace login y abre la sala con el modo automático en Fácil y sin pausa. */
    private Jugador conectar(String nombre) throws Exception {
        Jugador j = new Jugador();
        PantallaLogin login = new PantallaLogin();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        j.cliente = new ClienteGo(conexion, nombre, "localhost", servidor.getPuerto(), login);
        j.cliente.enviar(new Mensaje(Comando.LOGIN, nombre, "1234"));
        esperarEnSwing(3000, login.dentro::get);
        SwingUtilities.invokeAndWait(() -> {
            j.sala = new SalaFrame(j.cliente);
            j.sala.setModoAutomatico(true, NivelIA.FACIL);
            j.sala.setPausaIA(0);
            j.cliente.setPantalla(j.sala);
        });
        return j;
    }

    private static boolean terminada(Jugador j) {
        return j.sala.getPartida().map(p -> p.getEstado().getFase() == Fase.TERMINADA).orElse(false);
    }

    /** Espera a que se cumpla la condición, mirándola en el hilo de Swing. */
    private static void esperarEnSwing(long maximoMs, BooleanSupplier condicion) throws Exception {
        long limite = System.currentTimeMillis() + maximoMs;
        boolean[] cumplida = {false};
        while (!cumplida[0] && System.currentTimeMillis() < limite) {
            SwingUtilities.invokeAndWait(() -> cumplida[0] = condicion.getAsBoolean());
            Thread.sleep(50);
        }
        assertTrue(cumplida[0], "No se cumplió la condición a tiempo");
    }
}
