package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Las imágenes del tablero, dibujadas por código y guardadas para no repetir el trabajo en cada
 * repintado: la madera (con su veta) y las piedras de cada color, una vez por tamaño. Pintar un
 * tablero lleno pasa a ser copiar imágenes, que es muy barato.
 * <p>
 * Nada sale de ficheros: así no hay imágenes con licencia que incluir. Solo se usa desde el hilo
 * de Swing.
 */
final class AspectoTablero {

    // Constantes
    private static final Color MADERA_CLARA = new Color(232, 192, 120);
    private static final Color MADERA_OSCURA = new Color(196, 146, 78);
    private static final Color VETA = new Color(150, 98, 45);
    /** Semilla fija: la veta sale siempre igual (el tablero no "cambia de madera" al redimensionar). */
    private static final long SEMILLA_MADERA = 19;
    private static final int MAXIMO_EN_CACHE = 8;
    /** La veta se calcula una vez a este tamaño y luego solo se escala (calcularla es lento). */
    private static final int LADO_MADERA_BASE = 1024;

    // Atributos
    private static final Map<Integer, BufferedImage> MADERAS = new HashMap<>();
    private static BufferedImage maderaBase;   // null hasta que se pida la primera madera
    private static final Map<Integer, BufferedImage> NEGRAS = new HashMap<>();
    private static final Map<Integer, BufferedImage> BLANCAS = new HashMap<>();

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private AspectoTablero() {
    }

    // Metodos
    /**
     * @param lado los píxeles del lado del tablero
     * @return la madera de ese tamaño, con veta y un ligero brillo
     */
    static BufferedImage madera(int lado) {
        return guardada(MADERAS, lado, AspectoTablero::escalarMadera);
    }

    /** La madera base escalada a ese lado (rápido: una sola copia con interpolación). */
    private static BufferedImage escalarMadera(int lado) {
        if (maderaBase == null) {
            maderaBase = pintarMadera(LADO_MADERA_BASE);
        }
        int n = Math.max(1, lado);
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(maderaBase, 0, 0, n, n, null);
        g.dispose();
        return img;
    }

    /**
     * @param color  NEGRA o BLANCA
     * @param radio  el radio de la piedra en píxeles
     * @return la piedra con su sombra; la imagen mide (2 * radio + margen) y el centro de la
     *         piedra está en {@link #centroSprite(int)}
     */
    static BufferedImage piedra(Piedra color, int radio) {
        return color == Piedra.NEGRA ? guardada(NEGRAS, radio, r -> pintarPiedra(true, r))
                : guardada(BLANCAS, radio, r -> pintarPiedra(false, r));
    }

    /** @return dónde está el centro de la piedra dentro de su imagen (igual en x y en y) */
    static int centroSprite(int radio) {
        return radio + 2;
    }

    private static BufferedImage guardada(Map<Integer, BufferedImage> cache, int clave,
                                          java.util.function.IntFunction<BufferedImage> pintar) {
        BufferedImage imagen = cache.get(clave);
        if (imagen == null) {
            if (cache.size() >= MAXIMO_EN_CACHE) {
                cache.clear();   // al redimensionar mucho se acumulan tamaños que ya no se usan
            }
            imagen = pintar.apply(clave);
            cache.put(clave, imagen);
        }
        return imagen;
    }

    /** Madera: un degradado de fondo, vetas onduladas casi paralelas y algún nudo suave. */
    private static BufferedImage pintarMadera(int lado) {
        int n = Math.max(1, lado);
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Random azar = new Random(SEMILLA_MADERA);
        // Ruido de baja frecuencia para que las vetas no sean rectas: unas pocas ondas sumadas
        double[] fase = new double[4];
        double[] frecuencia = new double[4];
        double[] amplitud = new double[4];
        for (int k = 0; k < 4; k++) {
            fase[k] = azar.nextDouble() * Math.PI * 2;
            frecuencia[k] = (0.3 + azar.nextDouble() * 1.5) / n * Math.PI * 2;
            amplitud[k] = (1.5 + azar.nextDouble() * 4) * n / 600.0;
        }
        double vetas = 36 + azar.nextInt(10);
        double vetasFinas = vetas * 3.7;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double desvio = 0;
                for (int k = 0; k < 4; k++) {
                    desvio += amplitud[k] * Math.sin(y * frecuencia[k] + fase[k] + x * frecuencia[k] * 0.2);
                }
                double u = (x + desvio) / n;
                double anillo = u * vetas - Math.floor(u * vetas);               // 0..1 dentro de cada veta
                double fino = u * vetasFinas - Math.floor(u * vetasFinas);
                double oscuridad = Math.pow(Math.abs(anillo - 0.5) * 2, 10) * 0.30
                        + Math.pow(Math.abs(fino - 0.5) * 2, 14) * 0.10
                        + azar.nextDouble() * 0.025;                               // grano
                double fondo = 0.5 + 0.5 * Math.sin((x + y * 0.4) / n * Math.PI);  // aclara el centro
                Color c = mezclar(MADERA_OSCURA, MADERA_CLARA, 0.45 + 0.55 * fondo);
                c = mezclar(c, VETA, oscuridad);
                img.setRGB(x, y, c.getRGB());
            }
        }
        return img;
    }

    /**
     * Una piedra: sombra difusa, cuerpo con degradado esférico y un reflejo. Las blancas llevan
     * además unas franjas muy suaves, como las de las piedras de concha.
     */
    private static BufferedImage pintarPiedra(boolean negra, int r) {
        int c = centroSprite(r);
        int lado = 2 * c + Math.max(2, r / 5);   // sitio para la sombra, abajo a la derecha
        BufferedImage img = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // Sombra: un óvalo difuminado con un degradado radial que se desvanece
        float desplazamiento = Math.max(1f, r / 7f);
        Point2D centroSombra = new Point2D.Float(c + desplazamiento, c + desplazamiento);
        g.setPaint(new RadialGradientPaint(centroSombra, r * 1.08f, new float[] {0.75f, 1f},
                new Color[] {new Color(0, 0, 0, 95), new Color(0, 0, 0, 0)}));
        g.fill(new Ellipse2D.Float(c + desplazamiento - r * 1.1f, c + desplazamiento - r * 1.1f, r * 2.2f, r * 2.2f));

        // Cuerpo
        Point2D luz = new Point2D.Float(c - r * 0.35f, c - r * 0.4f);
        Color[] colores = negra
                ? new Color[] {new Color(92, 92, 96), new Color(28, 28, 30), new Color(8, 8, 9)}
                : new Color[] {new Color(255, 255, 255), new Color(236, 233, 226), new Color(190, 186, 178)};
        g.setPaint(new RadialGradientPaint(luz, r * 1.45f, new float[] {0f, 0.55f, 1f}, colores,
                MultipleGradientPaint.CycleMethod.NO_CYCLE));
        Ellipse2D cuerpo = new Ellipse2D.Float(c - r, c - r, 2f * r, 2f * r);
        g.fill(cuerpo);

        if (!negra) {
            // Franjas de concha, casi invisibles, recortadas a la piedra
            Graphics2D franjas = (Graphics2D) g.create();
            franjas.clip(cuerpo);
            franjas.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.07f));
            franjas.setColor(new Color(120, 110, 95));
            franjas.setStroke(new BasicStroke(Math.max(1f, r / 14f)));
            for (int k = -4; k <= 4; k++) {
                int desv = k * r / 4;
                franjas.drawArc(c - 2 * r + desv, c - 3 * r, 4 * r, 6 * r, 200, 60);
            }
            franjas.dispose();
            g.setColor(new Color(160, 155, 145, 150));   // borde suave para que no se pierda en la madera
            g.setStroke(new BasicStroke(1f));
            g.draw(cuerpo);
        }

        // Reflejo: una mancha pequeña y difusa arriba a la izquierda
        float rr = r * 0.42f;
        Point2D centroReflejo = new Point2D.Float(c - r * 0.38f, c - r * 0.42f);
        Color reflejo = negra ? new Color(255, 255, 255, 70) : new Color(255, 255, 255, 160);
        g.setPaint(new RadialGradientPaint(centroReflejo, rr, new float[] {0f, 1f},
                new Color[] {reflejo, new Color(255, 255, 255, 0)}));
        g.fill(new Ellipse2D.Float((float) centroReflejo.getX() - rr, (float) centroReflejo.getY() - rr,
                2 * rr, 2 * rr));
        g.dispose();
        return img;
    }

    /** Mezcla dos colores: t = 0 da a, t = 1 da b. */
    private static Color mezclar(Color a, Color b, double t) {
        double u = Math.max(0, Math.min(1, t));
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * u),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * u),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * u));
    }
}
