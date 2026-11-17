package es.uclm.go.server.gui;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GraficaActividadTest {

    @Test
    void guardaComoMuchoUnaHoraDeMuestrasYSePintaSinFallar() {
        GraficaActividad g = new GraficaActividad();
        g.setSize(200, 70);

        for (int i = 0; i < GraficaActividad.MUESTRAS + 30; i++) {
            g.anadir(i % 7, i % 3);
        }

        assertEquals(GraficaActividad.MUESTRAS, g.getNumeroMuestras());
        g.paint(new BufferedImage(200, 70, BufferedImage.TYPE_INT_RGB).getGraphics());
    }
}
