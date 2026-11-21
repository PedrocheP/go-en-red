package es.uclm.go.common.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExportadorIconosTest {

    @Test
    void escribeLosTresFicheros(@TempDir Path carpeta) throws IOException {
        ExportadorIconos.main(new String[] {carpeta.resolve("iconos").toString()});
        BufferedImage png = ImageIO.read(carpeta.resolve("iconos/go.png").toFile());
        assertEquals(ExportadorIconos.TAMANO_PNG, png.getWidth());
        assertTrue(Files.size(carpeta.resolve("iconos/go.ico")) > 0);
        assertTrue(Files.size(carpeta.resolve("iconos/go.icns")) > 0);
    }

    @Test
    void escribeLosIconosDeLaWebYElMascarableNoTieneEsquinasTransparentes(@TempDir Path carpeta) throws IOException {
        ExportadorIconos.main(new String[] {carpeta.resolve("iconos").toString(), carpeta.resolve("web").toString()});
        assertEquals(192, ImageIO.read(carpeta.resolve("web/icono-192.png").toFile()).getWidth());
        assertEquals(512, ImageIO.read(carpeta.resolve("web/icono-512.png").toFile()).getWidth());
        BufferedImage mascarable = ImageIO.read(carpeta.resolve("web/icono-maskable-512.png").toFile());
        assertEquals(512, mascarable.getWidth());
        assertEquals(255, mascarable.getRGB(0, 0) >>> 24);
        assertEquals(255, mascarable.getRGB(511, 511) >>> 24);
    }

    @Test
    void elIcoTieneUnIndiceQueApuntaACadaPng() throws IOException {
        byte[] ico = ExportadorIconos.ico();
        ByteBuffer b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, b.getShort(0));
        assertEquals(1, b.getShort(2));   // tipo icono
        int n = b.getShort(4);
        assertEquals(ExportadorIconos.TAMANOS_ICO.length, n);
        for (int i = 0; i < n; i++) {
            int entrada = 6 + 16 * i;
            int lado = Byte.toUnsignedInt(b.get(entrada));
            int tamano = b.getInt(entrada + 8);
            int posicion = b.getInt(entrada + 12);
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(ico, posicion, tamano));
            assertEquals(lado == 0 ? 256 : lado, img.getWidth());
            assertEquals(ExportadorIconos.TAMANOS_ICO[i], img.getWidth());
        }
    }

    @Test
    void elIcnsTieneCabeceraYCadaTipoConSuPng() throws IOException {
        byte[] icns = ExportadorIconos.icns();
        ByteBuffer b = ByteBuffer.wrap(icns).order(ByteOrder.BIG_ENDIAN);
        assertEquals("icns", new String(icns, 0, 4, StandardCharsets.US_ASCII));
        assertEquals(icns.length, b.getInt(4));
        int pos = 8;
        for (int i = 0; i < ExportadorIconos.TIPOS_ICNS.length; i++) {
            assertEquals(ExportadorIconos.TIPOS_ICNS[i], new String(icns, pos, 4, StandardCharsets.US_ASCII));
            int largo = b.getInt(pos + 4);
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(Arrays.copyOfRange(icns, pos + 8, pos + largo)));
            assertEquals(ExportadorIconos.TAMANOS_ICNS[i], img.getWidth());
            pos += largo;
        }
        assertEquals(icns.length, pos);
    }
}
