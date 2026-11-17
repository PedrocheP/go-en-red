package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Comprueba la tabla del historial, su gráfica y el aviso al pedir una partida. No muestra la ventana. */
class HistorialDialogTest {

    // Atributos
    private final List<Integer> pedidas = new ArrayList<>();
    private HistorialDialog dialogo;

    @BeforeEach
    void abrir() throws Exception {
        LocalDateTime t = LocalDateTime.of(2026, 11, 2, 18, 0);
        // De la más reciente a la más antigua
        List<PartidaHistorial> partidas = List.of(
                new PartidaHistorial(9, t, 9, Piedra.NEGRA, "luis", Piedra.NEGRA, Protocol.MOTIVO_ABANDONO,
                        null, 12, 1216, 16),
                new PartidaHistorial(6, t.minusHours(1), 9, Piedra.NEGRA, "eva", Piedra.BLANCA,
                        Protocol.MOTIVO_ABANDONO, null, 30, 1200, -16),
                new PartidaHistorial(4, t.minusDays(1), 13, Piedra.BLANCA, "", Piedra.NEGRA,
                        Protocol.MOTIVO_PUNTOS, new Score(50, 42.5), 120, null, null));
        SwingUtilities.invokeAndWait(() -> {
            dialogo = new HistorialDialog(null, "ana", partidas);
            dialogo.setVerPartida(pedidas::add);
        });
    }

    @AfterEach
    void cerrar() throws Exception {
        SwingUtilities.invokeAndWait(() -> dialogo.dispose());
    }

    @Test
    void muestraUnaFilaPorPartidaConElRivalEliminadoMarcado() {
        assertEquals(3, dialogo.getTabla().getRowCount());
        assertEquals("luis", dialogo.getTabla().getValueAt(0, 1));
        assertEquals("(eliminado)", dialogo.getTabla().getValueAt(2, 1));
        assertEquals("50.0 a 42.5", dialogo.getTabla().getValueAt(2, 6));
        assertEquals("—", dialogo.getTabla().getValueAt(0, 6));
    }

    @Test
    void verPartidaSoloSeActivaConUnaFilaElegidaYAvisaConSuNumero() throws Exception {
        assertFalse(dialogo.getBotonVer().isEnabled());

        SwingUtilities.invokeAndWait(() -> {
            dialogo.getTabla().setRowSelectionInterval(2, 2);
            dialogo.getBotonVer().doClick();
        });

        assertTrue(dialogo.getBotonVer().isEnabled());
        assertEquals(List.of(4), pedidas);
    }

    @Test
    void laGraficaSoloDibujaLasPartidasConEloDeLaMasAntiguaALaMasReciente() {
        GraficaElo grafica = dialogo.getGrafica();

        assertEquals(2, grafica.getNumeroPuntos());
        assertEquals(6, grafica.getPunto(0).getId());
        assertEquals(9, grafica.getPunto(1).getId());
    }

    @Test
    void elClicEnUnPuntoDeLaGraficaSeleccionaSuPartidaEnLaTabla() throws Exception {
        SwingUtilities.invokeAndWait(() -> dialogo.getGrafica().elegir(0));   // la partida 6

        assertEquals(1, dialogo.getTabla().getSelectedRow());
    }
}
