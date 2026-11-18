package es.uclm.go.common.gui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Guarda el {@link IconoPrograma} en los formatos que piden los instaladores de jpackage:
 * {@code go.png} (Linux), {@code go.ico} (Windows) y {@code go.icns} (Mac).
 * Los dos últimos se escriben a mano: los dos formatos admiten llevar dentro imágenes PNG,
 * así que basta con una cabecera y un índice delante de cada PNG.
 *
 * <pre>
 * java -cp go-ui/target/classes:go-core/target/classes \
 *     es.uclm.go.common.gui.ExportadorIconos instaladores/iconos
 * </pre>
 */
public final class ExportadorIconos {

    // Constantes
    /** Tamaños dentro del .ico (Windows usa 16, 32 y 48 en el escritorio y 256 en las vistas grandes). */
    static final int[] TAMANOS_ICO = {16, 24, 32, 48, 64, 128, 256};
    /** Tipos del .icns que admiten PNG y su tamaño: ic07 128, ic08 256, ic09 512, ic10 1024 (512 @2x). */
    static final String[] TIPOS_ICNS = {"ic07", "ic08", "ic09", "ic10"};
    static final int[] TAMANOS_ICNS = {128, 256, 512, 1024};
    /** Tamaño del PNG de Linux. */
    static final int TAMANO_PNG = 512;

    // Constructores
    private ExportadorIconos() {
    }

    // Metodos
    /**
     * Escribe go.png, go.ico y go.icns en la carpeta indicada (por defecto, instaladores/iconos).
     *
     * @param args la carpeta de destino (opcional)
     * @throws IOException si no se pueden escribir
     */
    public static void main(String[] args) throws IOException {
        Path carpeta = Path.of(args.length > 0 ? args[0] : "instaladores/iconos");
        exportar(carpeta);
        System.out.println("Iconos escritos en " + carpeta.toAbsolutePath());
    }

    /** Escribe los tres ficheros en la carpeta (la crea si no existe). */
    public static void exportar(Path carpeta) throws IOException {
        Files.createDirectories(carpeta);
        Files.write(carpeta.resolve("go.png"), png(TAMANO_PNG));
        Files.write(carpeta.resolve("go.ico"), ico());
        Files.write(carpeta.resolve("go.icns"), icns());
    }

    /** @return el icono en PNG del tamaño indicado */
    static byte[] png(int tamano) throws IOException {
        BufferedImage img = IconoPrograma.imagen(tamano);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        ImageIO.write(img, "png", salida);
        return salida.toByteArray();
    }

    /**
     * Formato ICO: cabecera de 6 bytes (0, tipo 1 = icono, número de imágenes), una entrada de 16
     * bytes por imagen (ancho, alto, colores, reservado, planos, bits por píxel, tamaño, posición)
     * y después las imágenes. Todo en little-endian; un ancho de 0 significa 256.
     */
    static byte[] ico() throws IOException {
        byte[][] imagenes = new byte[TAMANOS_ICO.length][];
        int total = 6 + 16 * TAMANOS_ICO.length;
        for (int i = 0; i < TAMANOS_ICO.length; i++) {
            imagenes[i] = png(TAMANOS_ICO[i]);
            total += imagenes[i].length;
        }
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 0).putShort((short) 1).putShort((short) TAMANOS_ICO.length);
        int posicion = 6 + 16 * TAMANOS_ICO.length;
        for (int i = 0; i < TAMANOS_ICO.length; i++) {
            int lado = TAMANOS_ICO[i] >= 256 ? 0 : TAMANOS_ICO[i];
            b.put((byte) lado).put((byte) lado).put((byte) 0).put((byte) 0);
            b.putShort((short) 1).putShort((short) 32);
            b.putInt(imagenes[i].length).putInt(posicion);
            posicion += imagenes[i].length;
        }
        for (byte[] img : imagenes) {
            b.put(img);
        }
        return b.array();
    }

    /**
     * Formato ICNS (Mac): "icns" + tamaño total, y después cada imagen como tipo (4 letras) +
     * tamaño (contando esos 8 bytes) + PNG. Todo en big-endian.
     */
    static byte[] icns() throws IOException {
        byte[][] imagenes = new byte[TIPOS_ICNS.length][];
        int total = 8;
        for (int i = 0; i < TIPOS_ICNS.length; i++) {
            imagenes[i] = png(TAMANOS_ICNS[i]);
            total += 8 + imagenes[i].length;
        }
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.BIG_ENDIAN);
        b.put("icns".getBytes(StandardCharsets.US_ASCII)).putInt(total);
        for (int i = 0; i < TIPOS_ICNS.length; i++) {
            b.put(TIPOS_ICNS[i].getBytes(StandardCharsets.US_ASCII)).putInt(8 + imagenes[i].length);
            b.put(imagenes[i]);
        }
        return b.array();
    }
}
