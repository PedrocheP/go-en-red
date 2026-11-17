package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import javax.swing.Icon;

/** Pequeña piedra dibujada, para usar como icono en etiquetas (turno, capturas...). */
public final class IconoPiedra implements Icon {

    // Atributos
    private final Piedra color;
    private final int tamano;

    // Constructores
    public IconoPiedra(Piedra color, int tamano) {
        this.color = color;
        this.tamano = tamano;
    }

    // Metodos
    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float r = tamano / 2f;
        Color brillo = color == Piedra.NEGRA ? new Color(110, 110, 110) : Color.WHITE;
        Color base = color == Piedra.NEGRA ? new Color(15, 15, 15) : new Color(200, 200, 195);
        g2.setPaint(new RadialGradientPaint(x + r * 0.7f, y + r * 0.7f, r * 1.3f,
                new float[] {0f, 1f}, new Color[] {brillo, base}));
        g2.fillOval(x, y, tamano, tamano);
        g2.dispose();
    }

    // Getters
    @Override
    public int getIconWidth() {
        return tamano;
    }

    @Override
    public int getIconHeight() {
        return tamano;
    }
}
