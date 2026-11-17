package es.uclm.go.common.gui;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Comprueba la navegación por la repetición. No muestra la ventana, pero necesita entorno gráfico. */
class RepeticionDialogTest {

    // Atributos
    private RepeticionDialog dialogo;

    /** Crea el diálogo en el hilo de Swing con una partida de 4 movimientos que acaba como se indique. */
    private void abrir(String motivo) throws Exception {
        Repeticion r = new Repeticion(5, LocalDateTime.of(2026, 11, 2, 18, 0), 9, 7.5, "ana", "luis",
                Piedra.NEGRA, motivo, null, List.of(
                Movimiento.colocar(1, Piedra.NEGRA, new Point(1, 0), 0, 500),
                Movimiento.colocar(2, Piedra.BLANCA, new Point(0, 0), 0, 500),
                Movimiento.colocar(3, Piedra.NEGRA, new Point(0, 1), 1, 3200),
                Movimiento.abandono(4, Piedra.BLANCA, 100)));
        SwingUtilities.invokeAndWait(() -> dialogo = new RepeticionDialog(null, r));
    }

    @AfterEach
    void cerrar() throws Exception {
        SwingUtilities.invokeAndWait(() -> dialogo.dispose());
    }

    @Test
    void empiezaConElTableroVacio() throws Exception {
        abrir(Protocol.MOTIVO_ABANDONO);

        assertEquals(0, dialogo.getPosicion());
        assertTrue(dialogo.getTextoMovimiento().startsWith("Tablero vacío"));
    }

    @Test
    void irAMuestraElMovimientoConSusCapturas() throws Exception {
        abrir(Protocol.MOTIVO_ABANDONO);

        SwingUtilities.invokeAndWait(() -> dialogo.irA(3));

        assertEquals("Negras en A8  ·  captura 1", dialogo.getTextoMovimiento());
        assertEquals(1, dialogo.getEstadoMostrado().getCapturas(Piedra.NEGRA));
        assertEquals(Piedra.VACIA, dialogo.getEstadoMostrado().getTablero().get(new Point(0, 0)));
    }

    @Test
    void fueraDeRangoSeAjustaAlPrincipioOAlFinal() throws Exception {
        abrir(Protocol.MOTIVO_ABANDONO);

        SwingUtilities.invokeAndWait(() -> dialogo.irA(99));
        assertEquals(4, dialogo.getPosicion());
        assertEquals("Blancas abandonan", dialogo.getTextoMovimiento());

        SwingUtilities.invokeAndWait(() -> dialogo.irA(-5));
        assertEquals(0, dialogo.getPosicion());
    }

    @Test
    void unaDesconexionSeDescribeComoTal() throws Exception {
        abrir(Protocol.MOTIVO_DESCONEXION);

        SwingUtilities.invokeAndWait(() -> dialogo.irA(4));

        assertEquals("Blancas se desconectan", dialogo.getTextoMovimiento());
    }

    @Test
    void reproducirDesdeElFinalVuelveAEmpezarYPausarLaDetiene() throws Exception {
        abrir(Protocol.MOTIVO_ABANDONO);

        SwingUtilities.invokeAndWait(() -> {
            dialogo.irA(4);
            dialogo.reproducir();
        });
        assertEquals(0, dialogo.getPosicion());
        assertTrue(dialogo.estaReproduciendo());

        SwingUtilities.invokeAndWait(() -> dialogo.pausar());
        assertFalse(dialogo.estaReproduciendo());
    }

    // Análisis con la IA

    @Test
    void alAnalizarLaGraficaSeRellenaConTodasLasPosiciones() throws Exception {
        abrir(Protocol.MOTIVO_ABANDONO);

        SwingUtilities.invokeAndWait(() -> {
            assertTrue(Double.isNaN(dialogo.getGrafica().getProbabilidad(0)));
            dialogo.analizar();
        });

        long limite = System.currentTimeMillis() + 15_000;
        boolean[] lleno = {false};
        while (!lleno[0] && System.currentTimeMillis() < limite) {
            SwingUtilities.invokeAndWait(() -> lleno[0] = !Double.isNaN(dialogo.getGrafica().getProbabilidad(4)));
            Thread.sleep(50);
        }
        assertTrue(lleno[0], "No se han analizado las 5 posiciones");
        SwingUtilities.invokeAndWait(() -> {
            for (int n = 0; n <= 4; n++) {
                double p = dialogo.getGrafica().getProbabilidad(n);
                assertTrue(p >= 0 && p <= 1);
            }
        });
    }
}
