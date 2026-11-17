package es.uclm.go.common.gui;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

/** Panel con esquinas redondeadas para agrupar información (estilo "tarjeta"). */
public final class Tarjeta extends JPanel {

    // Constantes
    private static final int RADIO = 14;

    // Constructores
    public Tarjeta() {
        setOpaque(false);   // el fondo lo pintamos nosotros, redondeado
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(10, 14, 12, 14));
    }

    // Metodos
    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(Tema.TARJETA);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), RADIO, RADIO);
        g2.dispose();
        super.paintComponent(g);
    }
}
