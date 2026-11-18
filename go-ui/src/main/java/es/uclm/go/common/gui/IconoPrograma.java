package es.uclm.go.common.gui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Icono del programa: una esquina de tablero de madera con una piedra negra y otra blanca.
 * Se dibuja con código a cualquier tamaño, así que el de las ventanas y el de los instaladores
 * (ver {@link ExportadorIconos}) son exactamente el mismo dibujo.
 */
public final class IconoPrograma {

    // Constantes
    /** Tamaños que se dan a las ventanas: el sistema elige el que mejor le encaja. */
    static final int[] TAMANOS_VENTANA = {16, 20, 24, 32, 40, 48, 64, 128, 256};
    private static final Color MADERA_CLARA = new Color(236, 198, 128);
    private static final Color MADERA_OSCURA = new Color(190, 138, 70);
    private static final Color LINEA = new Color(70, 45, 20);
    private static final Color BORDE = new Color(120, 80, 38);

    // Constructores
    private IconoPrograma() {
    }

    // Metodos
    /**
     * Dibuja el icono.
     *
     * @param tamano lado en píxeles (cuadrado, con fondo transparente en las esquinas redondeadas)
     * @return la imagen
     */
    public static BufferedImage imagen(int tamano) {
        if (tamano < 8) {
            throw new IllegalArgumentException("El icono tiene que medir al menos 8 píxeles: " + tamano);
        }
        BufferedImage img = new BufferedImage(tamano, tamano, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            dibujar(g, tamano);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** @return el icono en varios tamaños, para {@link Window#setIconImages(List)} */
    public static List<Image> imagenes() {
        List<Image> lista = new ArrayList<>();
        for (int t : TAMANOS_VENTANA) {
            lista.add(imagen(t));
        }
        return lista;
    }

    /** Pone el icono en una ventana (barra de tareas, Alt+Tab, esquina de la ventana). */
    public static void ponerEn(Window ventana) {
        ventana.setIconImages(imagenes());
    }

    private static void dibujar(Graphics2D g, int t) {
        double margen = t * 0.04;
        double lado = t - 2 * margen;
        double radio = t * 0.22;

        // Tablero: cuadrado redondeado de madera, más oscuro hacia abajo
        RoundRectangle2D tablero = new RoundRectangle2D.Double(margen, margen, lado, lado, radio, radio);
        g.setPaint(new GradientPaint(0, (float) margen, MADERA_CLARA, 0, (float) (margen + lado), MADERA_OSCURA));
        g.fill(tablero);

        // Rejilla de 4x4 líneas (en los iconos diminutos solo se ven las piedras)
        g.setClip(tablero);
        if (t >= 24) {
            g.setColor(LINEA);
            g.setStroke(new BasicStroke((float) Math.max(1, t / 64.0)));
            for (int i = 0; i < 4; i++) {
                double p = margen + lado * (0.2 + i * 0.2);
                g.draw(new Line2D.Double(margen, p, margen + lado, p));
                g.draw(new Line2D.Double(p, margen, p, margen + lado));
            }
        }
        g.setClip(null);
        g.setColor(BORDE);
        g.setStroke(new BasicStroke((float) Math.max(1, t / 48.0)));
        g.draw(tablero);

        // Dos piedras grandes en diagonal, la blanca un poco por debajo de la negra
        double d = lado * 0.46;
        piedra(g, margen + lado * 0.6 - d / 2, margen + lado * 0.6 - d / 2, d, false);
        piedra(g, margen + lado * 0.4 - d / 2, margen + lado * 0.4 - d / 2, d, true);
    }

    private static void piedra(Graphics2D g, double x, double y, double d, boolean negra) {
        // Sombra
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new Ellipse2D.Double(x + d * 0.05, y + d * 0.08, d, d));
        // Piedra con brillo arriba a la izquierda
        Color[] colores = negra
                ? new Color[] {new Color(100, 100, 104), new Color(30, 30, 32), new Color(8, 8, 9)}
                : new Color[] {Color.WHITE, new Color(236, 233, 226), new Color(185, 180, 170)};
        g.setPaint(new RadialGradientPaint((float) (x + d * 0.35), (float) (y + d * 0.3), (float) (d * 0.85),
                new float[] {0f, 0.55f, 1f}, colores));
        g.fill(new Ellipse2D.Double(x, y, d, d));
    }
}
