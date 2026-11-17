package es.uclm.go.common.gui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.Arrays;
import java.util.function.IntConsumer;
import javax.swing.JComponent;

/**
 * Gráfica de la probabilidad de ganar de las negras a lo largo de una partida, según la IA:
 * arriba del todo, las negras ganan seguro; abajo, las blancas. La zona de debajo de la línea
 * se pinta oscura y la de encima clara, así se ve de un vistazo quién iba por delante.
 * Los errores graves se marcan con un punto rojo. Se rellena poco a poco, según se analiza.
 * Al pulsar sobre ella se avisa del movimiento elegido.
 */
public final class GraficaProbabilidad extends JComponent {

    // Constantes
    private static final Color NEGRAS = new Color(30, 26, 22);
    private static final Color BLANCAS = new Color(225, 218, 205);
    private static final Color LINEA = new Color(214, 160, 70);
    private static final Color ERROR = new Color(220, 60, 50);
    private static final Color ACTUAL = new Color(120, 190, 100);
    private static final int MARGEN = 4;

    // Atributos
    /** probabilidad[n]: la de las negras después de n movimientos; NaN si aún no se ha analizado. */
    private final double[] probabilidad;
    private final boolean[] error;
    private int actual;
    private IntConsumer alElegir = n -> { };

    // Constructores
    /**
     * @param movimientos cuántos movimientos tiene la partida (habrá movimientos + 1 posiciones)
     */
    public GraficaProbabilidad(int movimientos) {
        this.probabilidad = new double[movimientos + 1];
        this.error = new boolean[movimientos + 1];
        Arrays.fill(probabilidad, Double.NaN);
        setPreferredSize(new Dimension(260, 110));
        setMinimumSize(new Dimension(120, 80));
        MouseAdapter raton = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                alElegir.accept(aMovimiento(e.getX()));
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                alElegir.accept(aMovimiento(e.getX()));
            }
        };
        addMouseListener(raton);
        addMouseMotionListener(raton);
    }

    // Metodos
    /**
     * @param n           la posición (movimientos aplicados)
     * @param probNegras  la probabilidad de que ganen las negras en ella, de 0 a 1
     * @param esError     true si el movimiento n fue un error grave
     */
    public void setDato(int n, double probNegras, boolean esError) {
        probabilidad[n] = probNegras;
        error[n] = esError;
        repaint();
    }

    /** Marca la posición que se está viendo. */
    public void setActual(int n) {
        this.actual = n;
        repaint();
    }

    /** Quién se entera cuando se pulsa sobre la gráfica (recibe el número de movimiento). */
    public void setAlElegir(IntConsumer alElegir) {
        this.alElegir = alElegir;
    }

    private int aMovimiento(int px) {
        int ultimo = probabilidad.length - 1;
        if (ultimo == 0) {
            return 0;
        }
        double fraccion = (px - MARGEN) / (double) Math.max(1, getWidth() - 2 * MARGEN);
        return (int) Math.max(0, Math.min(ultimo, Math.round(fraccion * ultimo)));
    }

    private double aX(int n) {
        int ultimo = Math.max(1, probabilidad.length - 1);
        return MARGEN + n * (getWidth() - 2.0 * MARGEN) / ultimo;
    }

    private double aY(double p) {
        return MARGEN + (1 - p) * (getHeight() - 2.0 * MARGEN);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(BLANCAS);
        g2.fillRect(0, 0, getWidth(), getHeight());

        // Zona oscura bajo la línea (hasta donde haya datos seguidos desde el principio)
        int conocidos = 0;
        while (conocidos < probabilidad.length && !Double.isNaN(probabilidad[conocidos])) {
            conocidos++;
        }
        if (conocidos > 0) {
            Path2D.Double zona = new Path2D.Double();
            Path2D.Double linea = new Path2D.Double();
            zona.moveTo(aX(0), getHeight());
            for (int n = 0; n < conocidos; n++) {
                zona.lineTo(aX(n), aY(probabilidad[n]));
                if (n == 0) {
                    linea.moveTo(aX(n), aY(probabilidad[n]));
                } else {
                    linea.lineTo(aX(n), aY(probabilidad[n]));
                }
            }
            zona.lineTo(aX(conocidos - 1), getHeight());
            zona.closePath();
            g2.setColor(NEGRAS);
            g2.fill(zona);
            g2.setColor(LINEA);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(linea);
        }

        // La mitad: por encima van ganando las negras
        g2.setColor(new Color(128, 128, 128, 140));
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[] {4f, 4f}, 0f));
        g2.drawLine(0, (int) aY(0.5), getWidth(), (int) aY(0.5));

        g2.setStroke(new BasicStroke(1f));
        for (int n = 0; n < probabilidad.length; n++) {
            if (error[n] && !Double.isNaN(probabilidad[n])) {
                g2.setColor(ERROR);
                g2.fillOval((int) aX(n) - 4, (int) aY(probabilidad[n]) - 4, 8, 8);
            }
        }
        g2.setColor(ACTUAL);
        g2.setStroke(new BasicStroke(2f));
        g2.drawLine((int) aX(actual), 0, (int) aX(actual), getHeight());
        g2.setColor(Tema.BORDE);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
        g2.dispose();
    }

    // Getters
    /** @return la probabilidad de las negras en la posición n, o NaN si aún no se sabe */
    public double getProbabilidad(int n) {
        return probabilidad[n];
    }

    /** @return true si el movimiento n está marcado como error grave */
    public boolean esError(int n) {
        return error[n];
    }
}
