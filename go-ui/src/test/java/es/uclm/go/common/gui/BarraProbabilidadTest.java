package es.uclm.go.common.gui;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BarraProbabilidadTest {

    @Test
    void guardaLaProbabilidadYSinDatoVale() {
        BarraProbabilidad barra = new BarraProbabilidad();
        assertEquals(-1, barra.getProbabilidadNegras());

        barra.setProbabilidadNegras(0.62);
        assertEquals(0.62, barra.getProbabilidadNegras());

        barra.setProbabilidadNegras(1.5);   // se ajusta al máximo
        assertEquals(1.0, barra.getProbabilidadNegras());

        barra.setProbabilidadNegras(-0.3);
        assertEquals(-1, barra.getProbabilidadNegras());
    }

    @Test
    void laParteIzquierdaEsOscuraYLaDerechaClaraSegunLaProbabilidad() {
        BarraProbabilidad barra = new BarraProbabilidad();
        barra.setSize(200, 22);
        barra.setProbabilidadNegras(0.75);
        BufferedImage imagen = new BufferedImage(200, 22, BufferedImage.TYPE_INT_RGB);

        barra.paint(imagen.getGraphics());

        int oscuro = brillo(imagen.getRGB(120, 11));   // dentro del 75 % de las negras, sin texto
        int claro = brillo(imagen.getRGB(170, 4));     // en la parte de las blancas
        assertEquals(true, oscuro < 80, "Debería ser oscuro: " + oscuro);
        assertEquals(true, claro > 180, "Debería ser claro: " + claro);
    }

    private static int brillo(int rgb) {
        return ((rgb >> 16 & 0xff) + (rgb >> 8 & 0xff) + (rgb & 0xff)) / 3;
    }
}
