package es.uclm.go.common.gui;

import es.uclm.go.common.protocol.PartidaHistorial;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.JPanel;

/**
 * Gráfica de línea con la evolución del Elo de un jugador, de la partida más antigua (izquierda)
 * a la más reciente (derecha). Cada punto es una partida: verde si la ganó, rojo si la perdió y
 * claro si fue empate. Al pasar el ratón por un punto se muestran sus datos y al hacer clic se
 * avisa al oyente con el número de esa partida. Se dibuja entera con Java2D.
 */
public final class GraficaElo extends JPanel {

    // Constantes
    private static final int ELO_INICIAL = 1200;   // el mismo que Estadisticas.ELO_INICIAL del servidor
    private static final int IZQUIERDA = 52;
    private static final int DERECHA = 18;
    private static final int ARRIBA = 14;
    private static final int ABAJO = 24;
    private static final int RADIO = 4;
    private static final int RADIO_RESALTADO = 7;
    private static final int DISTANCIA_RATON = 12;
    private static final int LINEAS_GUIA = 4;
    private static final Color LINEA = new Color(214, 170, 96);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    // Atributos
    private final List<PartidaHistorial> puntos = new ArrayList<>();   // solo las que tienen Elo, de antigua a reciente
    private int resaltado = -1;                                         // punto bajo el ratón, o -1
    private IntConsumer alElegir = id -> { };

    // Constructores
    /**
     * @param partidas las partidas del historial, de la más reciente a la más antigua
     *                 (las que no tienen Elo no se dibujan)
     */
    public GraficaElo(List<PartidaHistorial> partidas) {
        for (int i = partidas.size() - 1; i >= 0; i--) {
            if (partidas.get(i).getElo().isPresent()) {
                puntos.add(partidas.get(i));
            }
        }
        setOpaque(false);
        setPreferredSize(new Dimension(400, 180));
        MouseAdapter raton = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                resaltar(indiceEn(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                resaltar(-1);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = indiceEn(e.getX(), e.getY());
                if (i >= 0) {
                    elegir(i);
                }
            }
        };
        addMouseListener(raton);
        addMouseMotionListener(raton);
    }

    // Metodos
    /** Quién se entera cuando se hace clic en un punto (recibe el número de la partida). */
    public void setAlElegir(IntConsumer alElegir) {
        this.alElegir = alElegir;
    }

    /** Avisa al oyente con la partida del punto i (lo usa el clic y los tests). */
    void elegir(int i) {
        alElegir.accept(puntos.get(i).getId());
    }

    /**
     * El punto que está bajo (x, y), mirando a menos de unos píxeles.
     *
     * @return su índice (0 = el más antiguo), o -1 si no hay ninguno cerca
     */
    int indiceEn(int x, int y) {
        if (puntos.size() < 2) {
            return -1;
        }
        int mejor = -1;
        double distanciaMejor = DISTANCIA_RATON;
        for (int i = 0; i < puntos.size(); i++) {
            double distancia = Math.hypot(x - xDe(i), y - yDe(i));
            if (distancia <= distanciaMejor) {
                distanciaMejor = distancia;
                mejor = i;
            }
        }
        return mejor;
    }

    private void resaltar(int i) {
        if (i != resaltado) {
            resaltado = i;
            setCursor(Cursor.getPredefinedCursor(i >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            repaint();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (puntos.size() < 2) {
            dibujarSinDatos(g2);
        } else {
            dibujarGuias(g2);
            dibujarLinea(g2);
            dibujarPuntos(g2);
            if (resaltado >= 0) {
                dibujarDetalle(g2, resaltado);
            }
        }
        g2.dispose();
    }

    private void dibujarSinDatos(Graphics2D g2) {
        String texto = "Juega al menos dos partidas para ver la evolución del Elo.";
        g2.setFont(Tema.NORMAL);
        g2.setColor(Tema.TEXTO_SUAVE);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(texto, (getWidth() - fm.stringWidth(texto)) / 2, getHeight() / 2);
    }

    /** Líneas horizontales con su valor a la izquierda, la del Elo inicial discontinua y los rótulos de abajo. */
    private void dibujarGuias(Graphics2D g2) {
        g2.setFont(Tema.NORMAL.deriveFont(11f));
        FontMetrics fm = g2.getFontMetrics();
        double minimo = getMinimo();
        double maximo = getMaximo();
        for (int i = 0; i <= LINEAS_GUIA; i++) {
            double valor = maximo - (maximo - minimo) * i / LINEAS_GUIA;
            int y = (int) Math.round(yDeValor(valor));
            g2.setColor(Tema.BORDE);
            g2.setStroke(new BasicStroke(1f));
            g2.drawLine(IZQUIERDA, y, getWidth() - DERECHA, y);
            String texto = String.valueOf(Math.round(valor));
            g2.setColor(Tema.TEXTO_SUAVE);
            g2.drawString(texto, IZQUIERDA - 8 - fm.stringWidth(texto), y + fm.getAscent() / 2 - 1);
        }
        int yInicial = (int) Math.round(yDeValor(ELO_INICIAL));
        g2.setColor(Tema.TEXTO_SUAVE);
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {5f, 5f}, 0f));
        g2.drawLine(IZQUIERDA, yInicial, getWidth() - DERECHA, yInicial);
        g2.drawString(String.valueOf(ELO_INICIAL), getWidth() - DERECHA - fm.stringWidth("1200"), yInicial - 3);

        int yAbajo = getHeight() - 6;
        g2.drawString("más antigua", IZQUIERDA, yAbajo);
        String reciente = "más reciente";
        g2.drawString(reciente, getWidth() - DERECHA - fm.stringWidth(reciente), yAbajo);
    }

    /** La línea que une los puntos y, debajo, un degradado que se desvanece hacia abajo. */
    private void dibujarLinea(Graphics2D g2) {
        Path2D.Double linea = new Path2D.Double();
        for (int i = 0; i < puntos.size(); i++) {
            if (i == 0) {
                linea.moveTo(xDe(i), yDe(i));
            } else {
                linea.lineTo(xDe(i), yDe(i));
            }
        }
        Path2D.Double area = new Path2D.Double(linea);
        int fondo = getHeight() - ABAJO;
        area.lineTo(xDe(puntos.size() - 1), fondo);
        area.lineTo(xDe(0), fondo);
        area.closePath();
        g2.setPaint(new GradientPaint(0, ARRIBA, transparente(LINEA, 90), 0, fondo, transparente(LINEA, 0)));
        g2.fill(area);

        g2.setColor(LINEA);
        g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(linea);
    }

    /** Un círculo por partida, del color de su resultado; el que está bajo el ratón, más grande. */
    private void dibujarPuntos(Graphics2D g2) {
        for (int i = 0; i < puntos.size(); i++) {
            int r = i == resaltado ? RADIO_RESALTADO : RADIO;
            int x = (int) Math.round(xDe(i));
            int y = (int) Math.round(yDe(i));
            g2.setColor(Tema.TARJETA);
            g2.fillOval(x - r - 2, y - r - 2, 2 * r + 4, 2 * r + 4);
            g2.setColor(colorDe(puntos.get(i)));
            g2.fillOval(x - r, y - r, 2 * r, 2 * r);
        }
    }

    /** Recuadro con la fecha, el rival, el resultado y el Elo de la partida bajo el ratón. */
    private void dibujarDetalle(Graphics2D g2, int i) {
        PartidaHistorial p = puntos.get(i);
        String linea1 = FECHA.format(p.getFecha()) + "  ·  contra " + Textos.nombre(p.getRival());
        String linea2 = Textos.resultado(p.getResultado()) + "  ·  Elo " + Textos.elo(p);
        g2.setFont(Tema.NORMAL.deriveFont(12f));
        FontMetrics fm = g2.getFontMetrics();
        int ancho = Math.max(fm.stringWidth(linea1), fm.stringWidth(linea2)) + 20;
        int alto = fm.getHeight() * 2 + 12;
        int x = (int) Math.round(xDe(i)) + 12;
        int y = (int) Math.round(yDe(i)) - alto - 8;
        x = Math.min(x, getWidth() - ancho - 2);    // que no se salga por la derecha
        x = Math.max(x, 2);
        y = Math.max(y, 2);                          // ni por arriba
        g2.setColor(Tema.CAMPO);
        g2.fillRoundRect(x, y, ancho, alto, 10, 10);
        g2.setColor(Tema.BORDE);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRoundRect(x, y, ancho, alto, 10, 10);
        g2.setColor(Tema.TEXTO);
        g2.drawString(linea1, x + 10, y + 6 + fm.getAscent());
        g2.setColor(colorDe(p));
        g2.drawString(linea2, x + 10, y + 6 + fm.getHeight() + fm.getAscent());
    }

    private static Color colorDe(PartidaHistorial p) {
        return switch (p.getResultado()) {
            case GANADA -> Tema.OK;
            case PERDIDA -> Tema.ERROR;
            case EMPATADA -> Tema.TEXTO;
        };
    }

    private static Color transparente(Color c, int alfa) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alfa);
    }

    /** Coordenada x del punto i: el primero en el borde izquierdo y el último en el derecho. */
    private double xDe(int i) {
        double ancho = getWidth() - IZQUIERDA - DERECHA;
        return IZQUIERDA + ancho * i / (puntos.size() - 1);
    }

    private double yDe(int i) {
        return yDeValor(puntos.get(i).getElo().orElseThrow());
    }

    /** Pasa un valor de Elo a la coordenada y: el máximo arriba, el mínimo abajo. */
    private double yDeValor(double valor) {
        double alto = getHeight() - ARRIBA - ABAJO;
        return ARRIBA + alto * (getMaximo() - valor) / (getMaximo() - getMinimo());
    }

    /** Lo que llega más abajo la gráfica: el menor Elo (contando el inicial) menos un margen. */
    private double getMinimo() {
        int minimo = ELO_INICIAL;
        for (PartidaHistorial p : puntos) {
            minimo = Math.min(minimo, p.getElo().orElseThrow());
        }
        return minimo - getMargen();
    }

    /** Lo que llega más arriba la gráfica: el mayor Elo (contando el inicial) más un margen. */
    private double getMaximo() {
        int maximo = ELO_INICIAL;
        for (PartidaHistorial p : puntos) {
            maximo = Math.max(maximo, p.getElo().orElseThrow());
        }
        return maximo + getMargen();
    }

    /** Hueco arriba y abajo para que ningún punto toque el borde: un 15 % del rango, al menos 10. */
    private double getMargen() {
        int minimo = ELO_INICIAL;
        int maximo = ELO_INICIAL;
        for (PartidaHistorial p : puntos) {
            minimo = Math.min(minimo, p.getElo().orElseThrow());
            maximo = Math.max(maximo, p.getElo().orElseThrow());
        }
        return Math.max(10, (maximo - minimo) * 0.15);
    }

    // Getters
    /** @return cuántas partidas se dibujan (las que tienen Elo; para los tests) */
    int getNumeroPuntos() {
        return puntos.size();
    }

    /** @return la partida del punto i, 0 = la más antigua (para los tests) */
    PartidaHistorial getPunto(int i) {
        return puntos.get(i);
    }
}
