package es.uclm.go.common.gui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Locale;
import javax.swing.JComponent;

/**
 * Barra horizontal con la probabilidad de ganar de cada jugador según la IA: la parte negra
 * (izquierda) es la de las negras y la blanca, la de las blancas, con el porcentaje escrito en
 * cada lado. Sin dato, se ve vacía con un guion.
 */
public final class BarraProbabilidad extends JComponent {

    // Constantes
    private static final int ALTO = 22;
    private static final Color NEGRAS = new Color(25, 22, 20);
    private static final Color BLANCAS = new Color(240, 236, 228);

    // Atributos
    private double probabilidadNegras = -1;   // -1 = sin dato

    // Constructores
    public BarraProbabilidad() {
        setPreferredSize(new Dimension(200, ALTO));
        setMinimumSize(new Dimension(80, ALTO));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, ALTO));
    }

    // Metodos
    /**
     * @param probabilidadNegras de 0 a 1; un valor negativo deja la barra sin dato
     */
    public void setProbabilidadNegras(double probabilidadNegras) {
        this.probabilidadNegras = probabilidadNegras < 0 ? -1 : Math.min(1, probabilidadNegras);
        setToolTipText(probabilidadNegras < 0 ? null : "Según la IA: " + texto(this.probabilidadNegras)
                + " de ganar para las negras y " + texto(1 - this.probabilidadNegras) + " para las blancas");
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int ancho = getWidth() - 1;
        int alto = getHeight() - 1;
        int radio = alto;
        g2.setColor(Tema.CAMPO);
        g2.fillRoundRect(0, 0, ancho, alto, radio, radio);
        if (probabilidadNegras >= 0) {
            int corte = (int) Math.round(ancho * probabilidadNegras);
            g2.setClip(0, 0, corte, alto + 1);
            g2.setColor(NEGRAS);
            g2.fillRoundRect(0, 0, ancho, alto, radio, radio);
            g2.setClip(corte, 0, ancho - corte + 1, alto + 1);
            g2.setColor(BLANCAS);
            g2.fillRoundRect(0, 0, ancho, alto, radio, radio);
            g2.setClip(null);
            g2.setFont(Tema.PEQUENA);
            FontMetrics fm = g2.getFontMetrics();
            int y = (alto + fm.getAscent() - fm.getDescent()) / 2;
            g2.setColor(BLANCAS);
            g2.drawString(texto(probabilidadNegras), 8, y);
            g2.setColor(NEGRAS);
            String derecha = texto(1 - probabilidadNegras);
            g2.drawString(derecha, ancho - 8 - fm.stringWidth(derecha), y);
        } else {
            g2.setColor(Tema.TEXTO_SUAVE);
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString("—", (ancho - fm.stringWidth("—")) / 2, (alto + fm.getAscent() - fm.getDescent()) / 2);
        }
        g2.setColor(Tema.BORDE);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRoundRect(0, 0, ancho, alto, radio, radio);
        g2.dispose();
    }

    private static String texto(double p) {
        return String.format(Locale.ROOT, "%d %%", Math.round(100 * p));
    }

    // Getters
    /** @return la probabilidad de las negras que muestra, o -1 si no tiene dato */
    public double getProbabilidadNegras() {
        return probabilidadNegras;
    }
}
