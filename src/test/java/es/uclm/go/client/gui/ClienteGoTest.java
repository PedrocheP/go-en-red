package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Comprueba que ClienteGo entrega los mensajes en el hilo de Swing, en orden, a la pantalla actual. */
class ClienteGoTest {

    // Atributos
    private GoServer servidor;

    /** Pantalla falsa: apunta lo que recibe y si le llegó en el hilo de Swing. */
    private static final class PantallaFalsa implements PantallaCliente {
        private final List<String> recibidos = new ArrayList<>();
        private boolean siempreEnSwing = true;
        private boolean perdida;
        private ClienteGo cliente;
        private PantallaFalsa siguiente;   // si no es null, pasa a ella al recibir LOGIN_OK

        @Override
        public void recibir(Mensaje mensaje) {
            siempreEnSwing &= SwingUtilities.isEventDispatchThread();
            recibidos.add(mensaje.toLinea());
            if (mensaje.getComando() == Comando.LOGIN_OK && siguiente != null) {
                cliente.setPantalla(siguiente);
            }
        }

        @Override
        public void conexionPerdida() {
            siempreEnSwing &= SwingUtilities.isEventDispatchThread();
            perdida = true;
        }
    }

    @BeforeEach
    void arrancarServidor() throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.iniciar();
    }

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    /** Espera (como mucho 3 s) a que se cumpla la condición, mirándola en el hilo de Swing. */
    private static void esperarEnSwing(BooleanSupplier condicion) throws Exception {
        long limite = System.currentTimeMillis() + 3000;
        boolean[] cumplida = {false};
        while (!cumplida[0] && System.currentTimeMillis() < limite) {
            SwingUtilities.invokeAndWait(() -> cumplida[0] = condicion.getAsBoolean());
            Thread.sleep(20);
        }
        assertTrue(cumplida[0], "No se cumplió la condición a tiempo");
    }

    @Test
    void alCambiarDePantallaConLoginOkLaSiguienteRecibeTodoLoDemas() throws Exception {
        PantallaFalsa login = new PantallaFalsa();
        PantallaFalsa sala = new PantallaFalsa();
        login.siguiente = sala;
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        ClienteGo cliente = new ClienteGo(conexion, "ana", "localhost", servidor.getPuerto(), login);
        login.cliente = cliente;

        cliente.enviar(new Mensaje(Comando.LOGIN, "ana", "1234"));

        esperarEnSwing(() -> sala.recibidos.size() >= 3);
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(List.of("LOGIN_OK|ana"), login.recibidos);
            assertEquals(List.of("INFO|Bienvenido: te has registrado como jugador nuevo.",
                    "PLAYERS|ana,SALA", "GAMES|"), sala.recibidos);
            assertTrue(login.siempreEnSwing && sala.siempreEnSwing);
        });
        cliente.cerrar();
    }

    @Test
    void laConexionPerdidaTambienLlegaEnElHiloDeSwing() throws Exception {
        PantallaFalsa pantalla = new PantallaFalsa();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        new ClienteGo(conexion, "ana", "localhost", servidor.getPuerto(), pantalla);

        servidor.detener();

        esperarEnSwing(() -> pantalla.perdida);
        SwingUtilities.invokeAndWait(() -> assertTrue(pantalla.siempreEnSwing));
    }
}
