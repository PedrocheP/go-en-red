package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de la partida local, entre dos personas y contra la IA (sin pausa entre jugadas).
 * No muestra ninguna ventana, pero necesita un entorno gráfico.
 */
class PartidaLocalFrameTest {

    // Atributos
    private PartidaLocalFrame partida;

    @AfterEach
    void cerrar() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (partida != null) {
                partida.dispose();
            }
        });
    }

    @Test
    void sinIAJueganLasDosPersonasComoAntes() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            partida = new PartidaLocalFrame(9, 7.5);
            partida.pulsar(new Point(4, 4));
            partida.pulsar(new Point(3, 3));

            assertFalse(partida.hayIA());
            assertFalse(partida.isIAPensando());
            assertEquals(Piedra.NEGRA, partida.getEstado().getTablero().get(new Point(4, 4)));
            assertEquals(Piedra.BLANCA, partida.getEstado().getTablero().get(new Point(3, 3)));
        });
    }

    @Test
    void siLaIALlevaNegrasEmpiezaElla() throws Exception {
        abrir(Piedra.NEGRA, NivelIA.FACIL);
        SwingUtilities.invokeAndWait(() -> assertTrue(partida.isIAPensando()));

        esperar(() -> partida.getEstado().getNumeroJugada() == 1);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Piedra.BLANCA, partida.getEstado().getTurno());   // ahora me toca a mí
            assertFalse(partida.isIAPensando());
        });
    }

    @Test
    void laIAContestaATuJugada() throws Exception {
        abrir(Piedra.BLANCA, NivelIA.FACIL);
        SwingUtilities.invokeAndWait(() -> {
            assertFalse(partida.isIAPensando());   // empiezo yo, con negras
            partida.pulsar(new Point(4, 4));
            assertTrue(partida.isIAPensando());
        });

        esperar(() -> partida.getEstado().getNumeroJugada() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(Piedra.NEGRA, partida.getEstado().getTurno());
            assertFalse(partida.isIAPensando());
        });
    }

    @Test
    void mientrasPiensaLaIALosClicsNoJuegan() throws Exception {
        abrir(Piedra.BLANCA, NivelIA.NORMAL);   // piensa 1 s
        SwingUtilities.invokeAndWait(() -> {
            partida.pulsar(new Point(4, 4));
            partida.pulsar(new Point(2, 2));   // es el turno de la IA: no hace nada

            assertEquals(Piedra.VACIA, partida.getEstado().getTablero().get(new Point(2, 2)));
            assertEquals(1, partida.getEstado().getNumeroJugada());
        });
    }

    @Test
    void siPasasYLaIATambienEmpiezaElRecuentoConSuPropuesta() throws Exception {
        abrir(Piedra.BLANCA, NivelIA.FACIL);
        // Con el tablero vacío, las blancas ganan por el komi: si las negras pasan, la IA también
        SwingUtilities.invokeAndWait(() -> partida.pulsarPasar());

        esperar(() -> partida.getEstado().getFase() == Fase.RECUENTO && !partida.isIAPensando());

        SwingUtilities.invokeAndWait(() -> assertTrue(partida.getMuertas().isEmpty()));
    }

    @Test
    void alCerrarLaVentanaLaIADejaDePensar() throws Exception {
        abrir(Piedra.BLANCA, NivelIA.NORMAL);
        SwingUtilities.invokeAndWait(() -> partida.pulsar(new Point(4, 4)));
        GameState[] estado = new GameState[1];

        SwingUtilities.invokeAndWait(() -> {
            estado[0] = partida.getEstado();
            partida.dispose();
            assertFalse(partida.isIAPensando());
        });
        Thread.sleep(1500);   // más de lo que habría tardado en pensar

        SwingUtilities.invokeAndWait(() -> assertEquals(1, estado[0].getNumeroJugada()));
    }

    @Test
    void elDialogoDevuelveLoElegido() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            PartidaIADialog d = new PartidaIADialog(null);
            PartidaIADialog.Opciones o = d.getOpciones(new Random(1));
            d.dispose();

            assertEquals(9, o.getTamano());
            assertEquals(NivelIA.NORMAL, o.getNivel());
            assertTrue(o.getColorJugador() == Piedra.NEGRA || o.getColorJugador() == Piedra.BLANCA);
        });
    }

    // Metodos
    private void abrir(Piedra colorIA, NivelIA nivel) throws Exception {
        SwingUtilities.invokeAndWait(() -> partida = new PartidaLocalFrame(9, 7.5, colorIA, nivel, 0));
    }

    /** Espera (como mucho 5 s) a que se cumpla la condición, mirándola en el hilo de Swing. */
    private static void esperar(BooleanSupplier condicion) throws Exception {
        long limite = System.currentTimeMillis() + 5000;
        boolean[] cumplida = {false};
        while (!cumplida[0] && System.currentTimeMillis() < limite) {
            SwingUtilities.invokeAndWait(() -> cumplida[0] = condicion.getAsBoolean());
            Thread.sleep(20);
        }
        assertTrue(cumplida[0], "No se cumplió la condición a tiempo");
    }

    // Análisis: barra de probabilidad y pista

    @Test
    void laBarraSeLlenaSolaYLaPistaEsUnaJugadaLegal() throws Exception {
        SwingUtilities.invokeAndWait(() -> partida = new PartidaLocalFrame(9, 7.5));

        esperar(() -> partida.getProbabilidadMostrada() >= 0);   // analiza la posición inicial él solo
        SwingUtilities.invokeAndWait(() -> {
            double p = partida.getProbabilidadMostrada();
            assertTrue(p > 0.2 && p < 0.8, "Al empezar nadie va muy por delante: " + p);
            partida.pulsarPista();
            Point pista = partida.getAnalisis().getMejor().orElseThrow();
            assertTrue(es.uclm.go.common.model.GoRules.esLegal(partida.getEstado(), Piedra.NEGRA, pista));
        });
    }

    @Test
    void trasJugarSeAnalizaLaPosicionNueva() throws Exception {
        SwingUtilities.invokeAndWait(() -> partida = new PartidaLocalFrame(9, 7.5));
        esperar(() -> partida.getAnalisis() != null);

        SwingUtilities.invokeAndWait(() -> partida.pulsar(new Point(4, 4)));

        esperar(() -> partida.getAnalisis().getNumeroJugada() == 1);
    }
}
