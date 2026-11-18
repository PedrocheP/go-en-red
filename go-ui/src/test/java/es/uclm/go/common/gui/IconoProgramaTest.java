package es.uclm.go.common.gui;

import org.junit.jupiter.api.Test;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconoProgramaTest {

    @Test
    void dibujaElTamanoPedidoConEsquinasTransparentes() {
        BufferedImage img = IconoPrograma.imagen(128);
        assertEquals(128, img.getWidth());
        assertEquals(128, img.getHeight());
        assertEquals(0, img.getRGB(0, 0) >>> 24, "la esquina queda fuera del cuadrado redondeado");
        assertEquals(255, img.getRGB(10, 64) >>> 24, "el borde izquierdo es madera opaca");
    }

    @Test
    void lasPiedrasSonNegraYBlanca() {
        BufferedImage img = IconoPrograma.imagen(256);
        // Centro de la negra (arriba a la izquierda) y zona solo de la blanca (abajo a la derecha)
        assertTrue(brillo(img.getRGB(115, 115)) < 80, "la piedra negra es oscura");
        assertTrue(brillo(img.getRGB(175, 175)) > 170, "la piedra blanca es clara");
    }

    @Test
    void daTodosLosTamanosDeVentana() {
        List<Image> imagenes = IconoPrograma.imagenes();
        assertEquals(IconoPrograma.TAMANOS_VENTANA.length, imagenes.size());
        for (int i = 0; i < imagenes.size(); i++) {
            assertEquals(IconoPrograma.TAMANOS_VENTANA[i], imagenes.get(i).getWidth(null));
        }
    }

    @Test
    void noAdmiteIconosDiminutos() {
        assertThrows(IllegalArgumentException.class, () -> IconoPrograma.imagen(4));
    }

    private static int brillo(int argb) {
        return (((argb >> 16) & 0xFF) + ((argb >> 8) & 0xFF) + (argb & 0xFF)) / 3;
    }
}
