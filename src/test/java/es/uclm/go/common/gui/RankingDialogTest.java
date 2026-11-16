package es.uclm.go.common.gui;

import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RankingDialogTest {

    @Test
    void laListaPorVictoriasRespetaElOrdenDeLlegadaYLaDeEloSeOrdenaSola() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RankingDialog ranking = new RankingDialog(null);

            ranking.anadirFila("ana", 10, 9, 1250);
            ranking.anadirFila("luis", 20, 12, 1400);
            ranking.anadirFila("Eva", 8, 4, 1250);

            assertEquals(List.of("ana", "luis", "Eva"), ranking.getJugadoresPorVictorias());
            assertEquals(List.of("luis", "ana", "Eva"), ranking.getJugadoresPorElo());   // a igual Elo, alfabético
            ranking.dispose();
        });
    }

    @Test
    void seAbrePorVictoriasYElBotonCambiaALaDeElo() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RankingDialog ranking = new RankingDialog(null);
            assertFalse(ranking.isPorElo());

            ranking.verPorElo();

            assertTrue(ranking.isPorElo());
            ranking.dispose();
        });
    }

    @Test
    void limpiarVaciaLasDosListas() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RankingDialog ranking = new RankingDialog(null);
            ranking.anadirFila("ana", 10, 9, 1250);

            ranking.limpiar();

            assertTrue(ranking.getJugadoresPorVictorias().isEmpty());
            assertTrue(ranking.getJugadoresPorElo().isEmpty());
            ranking.dispose();
        });
    }
}
