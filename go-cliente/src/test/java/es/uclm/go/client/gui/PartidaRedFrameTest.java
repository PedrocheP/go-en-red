package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.client.NivelIA;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.awt.Component;
import java.awt.Container;
import javax.swing.JCheckBox;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprueba que la ventana de partida aplica bien a su copia del estado lo que llega del servidor.
 * No muestra ninguna ventana (no se llama a setVisible), pero necesita un entorno gráfico:
 * en Windows funciona sin más.
 */
class PartidaRedFrameTest {

    // Atributos
    private GoServer servidor;
    private ClienteGo cliente;
    private SalaFrame sala;
    private PartidaRedFrame partida;

    /** Pantalla que no hace nada: la del cliente mientras se crean las ventanas de prueba. */
    private static final class PantallaVacia implements PantallaCliente {
        @Override
        public void recibir(Mensaje mensaje) { }

        @Override
        public void conexionPerdida() { }
    }

    @BeforeEach
    void arrancar() throws Exception {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.iniciar();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        cliente = new ClienteGo(conexion, "ana", "localhost", servidor.getPuerto(), new PantallaVacia());
        SwingUtilities.invokeAndWait(() -> sala = new SalaFrame(cliente));
    }

    @AfterEach
    void parar() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (partida != null) {
                partida.dispose();
            }
            sala.dispose();
        });
        cliente.cerrar();
        servidor.detener();
    }

    /** Crea la ventana con ese START (sin mostrarla) y le pasa los mensajes, en el hilo de Swing. */
    private void abrir(String start, String... lineas) throws Exception {
        SwingUtilities.invokeAndWait(() -> partida = new PartidaRedFrame(cliente, sala, Mensaje.parsear(start)));
        recibir(lineas);
    }

    /** Como abrir, pero con el modo automático activado (nivel Normal: piensa 1 s). */
    private void abrirAutomatica(String start, String... lineas) throws Exception {
        SwingUtilities.invokeAndWait(() -> partida = new PartidaRedFrame(cliente, sala, Mensaje.parsear(start),
                true, NivelIA.NORMAL, 0));
        recibir(lineas);
    }

    private void recibir(String... lineas) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (String linea : lineas) {
                partida.recibir(Mensaje.parsear(linea));
            }
        });
    }

    @Test
    void lasJugadasRecibidasSeAplicanALaCopiaConSusCapturas() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA",
                "MOVED|NEGRA|1|0", "MOVED|BLANCA|0|0", "MOVED|NEGRA|0|1");

        GameState estado = partida.getEstado();
        assertEquals(Piedra.NEGRA, partida.getMiColor());
        assertEquals(Piedra.VACIA, estado.getTablero().get(new Point(0, 0)));   // la blanca capturada
        assertEquals(Piedra.NEGRA, estado.getTablero().get(new Point(1, 0)));
        assertEquals(1, estado.getCapturas(Piedra.NEGRA));
        assertEquals(Piedra.BLANCA, estado.getTurno());
        assertEquals(7.5, estado.getKomi());
    }

    @Test
    void dosPasesLlevanAlRecuentoYDeadSustituyeLasMuertasYAnulaLasAceptaciones() throws Exception {
        abrir("START|1|9|7.5|ana|luis|BLANCA",
                "MOVED|NEGRA|4|4", "MOVED|BLANCA|0|0", "PASSED|NEGRA", "PASSED|BLANCA", "SCORING",
                "DEAD|0,0", "ACCEPTED|NEGRA");

        assertEquals(Fase.RECUENTO, partida.getEstado().getFase());
        assertEquals(Set.of(new Point(0, 0)), partida.getMuertas());
        assertTrue(partida.haAceptado(Piedra.NEGRA));
        assertFalse(partida.haAceptado(Piedra.BLANCA));

        recibir("DEAD|");   // desmarcan: lista vacía

        assertTrue(partida.getMuertas().isEmpty());
        assertFalse(partida.haAceptado(Piedra.NEGRA));
    }

    @Test
    void resumedVuelveAJugarYBorraElRecuento() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA",
                "MOVED|NEGRA|4|4", "PASSED|BLANCA", "PASSED|NEGRA", "SCORING", "DEAD|4,4", "RESUMED");

        assertEquals(Fase.JUGANDO, partida.getEstado().getFase());
        assertTrue(partida.getMuertas().isEmpty());
        assertEquals(Piedra.NEGRA, partida.getEstado().getTablero().get(new Point(4, 4)));
    }

    @Test
    void gameOverPorPuntosTerminaLaCopiaConElMismoGanador() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA",
                "MOVED|NEGRA|2|2", "PASSED|BLANCA", "PASSED|NEGRA", "SCORING",
                "ACCEPTED|NEGRA", "ACCEPTED|BLANCA", "GAME_OVER|NEGRA|PUNTOS|81.0|7.5");

        assertEquals(Fase.TERMINADA, partida.getEstado().getFase());
        assertEquals(Piedra.NEGRA, partida.getEstado().getGanador());
    }

    @Test
    void gameOverPorAbandonoDuranteElRecuentoTambienTermina() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA",
                "MOVED|NEGRA|2|2", "PASSED|BLANCA", "PASSED|NEGRA", "SCORING", "DEAD|2,2",
                "GAME_OVER|BLANCA|ABANDONO|0.0|0.0");

        assertEquals(Fase.TERMINADA, partida.getEstado().getFase());
        assertEquals(Piedra.BLANCA, partida.getEstado().getGanador());
    }

    @Test
    void elEspectadorNoTieneColorYRecibeElHistorialComoJugadasNormales() throws Exception {
        abrir("START|7|13|6.5|ana|luis|ESPECTADOR",
                "MOVED|NEGRA|3|3", "MOVED|BLANCA|9|9", "PASSED|NEGRA");

        assertEquals(Piedra.VACIA, partida.getMiColor());
        assertFalse(partida.esJugador());
        assertEquals(13, partida.getEstado().getTablero().getTamano());
        assertEquals(Piedra.BLANCA, partida.getEstado().getTablero().get(new Point(9, 9)));
        assertEquals(Piedra.BLANCA, partida.getEstado().getTurno());
    }

    // Modo automatico

    @Test
    void laIASoloPiensaCuandoLeToca() throws Exception {
        abrirAutomatica("START|1|9|7.5|ana|luis|BLANCA");

        SwingUtilities.invokeAndWait(() -> {
            assertTrue(partida.isAutomatico());
            assertFalse(partida.isIAPensando());   // empiezan las negras
        });

        recibir("MOVED|NEGRA|4|4");

        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isIAPensando()));
    }

    @Test
    void alDesactivarElModoAutomaticoLaIADejaDePensar() throws Exception {
        abrirAutomatica("START|1|9|7.5|ana|luis|NEGRA");
        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isIAPensando()));

        SwingUtilities.invokeAndWait(() -> partida.setModoAutomatico(false));

        SwingUtilities.invokeAndWait(() -> {
            assertFalse(partida.isAutomatico());
            assertFalse(partida.isIAPensando());
        });
    }

    @Test
    void sePuedeActivarAMitadDePartida() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA", "MOVED|NEGRA|4|4", "MOVED|BLANCA|3|3");
        SwingUtilities.invokeAndWait(() -> assertFalse(partida.isIAPensando()));

        SwingUtilities.invokeAndWait(() -> partida.setModoAutomatico(true));

        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isIAPensando()));
    }

    @Test
    void alTerminarLaPartidaLaIADejaDePensar() throws Exception {
        abrirAutomatica("START|1|9|7.5|ana|luis|NEGRA");

        recibir("GAME_OVER|BLANCA|ABANDONO|0.0|0.0");

        SwingUtilities.invokeAndWait(() -> assertFalse(partida.isIAPensando()));
    }

    @Test
    void unEspectadorNuncaJuegaEnModoAutomatico() throws Exception {
        abrirAutomatica("START|7|9|7.5|ana|luis|ESPECTADOR");

        SwingUtilities.invokeAndWait(() -> {
            assertFalse(partida.isAutomatico());
            assertFalse(partida.isIAPensando());
        });
    }

    // Relojes

    @Test
    void conTiempoLosRelojesSePonenEnHoraConCadaClock() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA|600|30|3|0", "CLOCK|NEGRA|600000|3|600000|600000|3|600000");

        assertEquals(Piedra.NEGRA, partida.getReloj().getEnMarcha());
        assertEquals("10:00", partida.getTextoReloj(Piedra.BLANCA));

        recibir("MOVED|NEGRA|4|4", "CLOCK|BLANCA|0|2|30000|480000|3|480000");

        assertEquals(Piedra.BLANCA, partida.getReloj().getEnMarcha());
        assertEquals("0:30", partida.getTextoReloj(Piedra.NEGRA));     // en byo-yomi marca el periodo
        assertTrue(partida.getReloj().estaEnByoyomi(Piedra.NEGRA));
        assertEquals(2, partida.getReloj().getPeriodos(Piedra.NEGRA));
    }

    @Test
    void alTerminarPorTiempoElRelojSeParaYSeDiceElMotivo() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA|60|0|0|0", "CLOCK|NEGRA|60000|0|60000|60000|0|60000",
                "GAME_OVER|BLANCA|TIEMPO|0.0|0.0");

        assertEquals(Piedra.VACIA, partida.getReloj().getEnMarcha());
        assertEquals(GameState.Fase.TERMINADA, partida.getEstado().getFase());
    }

    @Test
    void unStartSinCamposDeTiempoEsUnaPartidaSinLimite() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA");

        assertFalse(partida.getReloj().getControl().tieneLimite());
        assertEquals("", partida.getTextoReloj(Piedra.NEGRA));
    }

    // Deshacer

    @Test
    void trasJugarSePuedePedirDeshacerYConUndoneSeVuelveAtras() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA", "MOVED|NEGRA|4|4");
        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isDeshacerActivo()));

        recibir("UNDONE|NEGRA");

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Piedra.VACIA, partida.getEstado().getTablero().get(new Point(4, 4)));
            assertEquals(Piedra.NEGRA, partida.getEstado().getTurno());
            assertFalse(partida.isDeshacerActivo());   // ahora me toca: no hay nada mío que deshacer
        });
    }

    @Test
    void siLePideElRivalElBotonSirveParaConcederlo() throws Exception {
        abrir("START|1|9|7.5|ana|luis|NEGRA", "MOVED|NEGRA|4|4", "MOVED|BLANCA|2|2");
        SwingUtilities.invokeAndWait(() -> assertFalse(partida.isDeshacerActivo()));   // me toca

        recibir("UNDO|BLANCA");

        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isDeshacerActivo()));
        recibir("UNDONE|BLANCA");
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Piedra.VACIA, partida.getEstado().getTablero().get(new Point(2, 2)));
            assertEquals(Piedra.BLANCA, partida.getEstado().getTurno());
            assertEquals(Piedra.NEGRA, partida.getEstado().getTablero().get(new Point(4, 4)));
        });
    }

    private static JCheckBox casillaSonido(Container c) {
        for (Component hijo : c.getComponents()) {
            if (hijo instanceof JCheckBox casilla && "Sonido".equals(casilla.getText())) {
                return casilla;
            }
            if (hijo instanceof Container interno) {
                JCheckBox r = casillaSonido(interno);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    @Test
    void laCasillaDeSonidoSilenciaYSeRecuerda() throws Exception {
        boolean antes = Preferencias.get().isSonido();
        try {
            Preferencias.get().setSonido(true);
            abrir("START|1|9|7.5|ana|luis|NEGRA");
            SwingUtilities.invokeAndWait(() -> {
                JCheckBox casilla = casillaSonido(partida.getContentPane());
                assertTrue(casilla != null && casilla.isSelected());
                casilla.doClick();
                assertFalse(Preferencias.get().isSonido());
                casilla.doClick();
                assertTrue(Preferencias.get().isSonido());
            });
        } finally {
            Preferencias.get().setSonido(antes);
        }
    }
}
