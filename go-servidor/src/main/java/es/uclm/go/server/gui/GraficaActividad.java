package es.uclm.go.server.gui;

import es.uclm.go.common.gui.Tema;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.ArrayDeque;
import java.util.Deque;
import javax.swing.JComponent;

/**
 * Gráfica pequeña de la actividad del servidor en la última hora: jugadores conectados (línea
 * dorada) y partidas en curso (línea verde). Guarda una muestra cada cierto tiempo y olvida las
 * más viejas. Se usa en el hilo de Swing.
 */
final class GraficaActividad extends JComponent {

    // Constantes
    /** Muestras que se guardan: con una cada 30 s, una hora. */
    static final int MUESTRAS = 120;
    private static final Color CONECTADOS = new Color(214, 160, 70);
    private static final Color PARTIDAS = new Color(120, 190, 100);
    private static final int MARGEN = 4;

    // Atributos
    private final Deque<int[]> muestras = new ArrayDeque<>();   // {conectados, partidas}

    // Constructores
    GraficaActividad() {
        setPreferredSize(new Dimension(200, 70));
        setMinimumSize(new Dimension(100, 50));
        setToolTipText("Última hora: conectados (dorado) y partidas (verde)");
    }

    // Metodos
    /** Apunta una muestra nueva y repinta. */
    void anadir(int conectados, int partidas) {
        muestras.addLast(new int[] {conectados, partidas});
        while (muestras.size() > MUESTRAS) {
            muestras.removeFirst();
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(Tema.CAMPO);
        g2.fillRect(0, 0, getWidth(), getHeight());
        int maximo = 1;
        for (int[] m : muestras) {
            maximo = Math.max(maximo, Math.max(m[0], m[1]));
        }
        dibujarLinea(g2, 0, maximo, CONECTADOS);
        dibujarLinea(g2, 1, maximo, PARTIDAS);
        g2.setColor(Tema.TEXTO_SUAVE);
        g2.setFont(Tema.PEQUENA);
        g2.drawString(String.valueOf(maximo), MARGEN + 2, MARGEN + 10);
        g2.dispose();
    }

    private void dibujarLinea(Graphics2D g2, int cual, int maximo, Color color) {
        if (muestras.isEmpty()) {
            return;
        }
        double ancho = getWidth() - 2.0 * MARGEN;
        double alto = getHeight() - 2.0 * MARGEN;
        Path2D.Double linea = new Path2D.Double();
        int i = MUESTRAS - muestras.size();   // las muestras se pegan a la derecha
        boolean primera = true;
        for (int[] m : muestras) {
            double x = MARGEN + ancho * i / (MUESTRAS - 1);
            double y = MARGEN + alto * (1 - m[cual] / (double) maximo);
            if (primera) {
                linea.moveTo(x, y);
                primera = false;
            } else {
                linea.lineTo(x, y);
            }
            i++;
        }
        g2.setColor(color);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(linea);
    }

    // Getters
    /** @return cuántas muestras tiene */
    int getNumeroMuestras() {
        return muestras.size();
    }
}
