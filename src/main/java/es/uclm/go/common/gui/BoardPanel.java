package es.uclm.go.common.gui;

import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Panel que dibuja un tablero de Go a partir de un GameState y avisa de los clics.
 * No aplica reglas: solo pinta lo que le dan y dice qué intersección se ha pulsado.
 */
public final class BoardPanel extends JPanel {

    // Constantes
    /** Letras de las columnas: en Go se salta la I para no confundirla con la J. */
    private static final String LETRAS = "ABCDEFGHJKLMNOPQRST";
    private static final int TAMANO_PREFERIDO = 640;
    private static final Color MADERA_CLARA = new Color(235, 196, 122);
    private static final Color MADERA_OSCURA = new Color(205, 155, 85);
    private static final Color LINEAS = new Color(40, 30, 20);
    private static final Color SOMBRA = new Color(0, 0, 0, 70);
    private static final Color MARCA_MUERTA = new Color(200, 30, 30);
    private static final Color PISTA = new Color(40, 170, 90);
    /** Por debajo de esta seguridad no se pinta nada en el mapa de propiedad. */
    private static final double PROPIEDAD_MINIMA = 0.25;

    // Atributos
    private GameState estado;
    private BoardListener listener = p -> { };   // por defecto no hace nada
    private Piedra colorFantasma = Piedra.VACIA;  // VACIA = no se pinta piedra fantasma
    private Point raton;                          // null si el ratón no está sobre una intersección
    private Set<Point> muertas = Set.of();
    private Map<Point, Piedra> territorio = Map.of();
    private Point pista;                          // null si no se muestra ninguna
    private double[][] propiedad;                 // null si no se muestra el territorio estimado

    // Geometría: se recalcula en cada repintado porque depende del tamaño del panel
    private int celda;
    private int origenX;
    private int origenY;

    // Constructores
    public BoardPanel(GameState estado) {
        this.estado = Objects.requireNonNull(estado);
        setPreferredSize(new Dimension(TAMANO_PREFERIDO, TAMANO_PREFERIDO));
        setBackground(Tema.FONDO);

        MouseAdapter oyente = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                Point p = aPunto(e.getX(), e.getY());
                if (p != null) {
                    listener.alPulsar(p);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                actualizarRaton(aPunto(e.getX(), e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                actualizarRaton(null);
            }
        };
        addMouseListener(oyente);
        addMouseMotionListener(oyente);
    }

    // Metodos
    /** Cambia la partida que se dibuja y repinta. Llamarlo también tras cada jugada. */
    public void setEstado(GameState estado) {
        this.estado = Objects.requireNonNull(estado);
        repaint();
    }

    /** Quién recibe los clics. */
    public void setListener(BoardListener listener) {
        this.listener = Objects.requireNonNull(listener);
    }

    /** Color de la piedra fantasma que sigue al ratón (VACIA para no mostrarla). */
    public void setColorFantasma(Piedra color) {
        this.colorFantasma = Objects.requireNonNull(color);
        repaint();
    }

    /** Muestra el recuento: piedras muertas marcadas y territorio de cada jugador. */
    public void setRecuento(Set<Point> muertas, Map<Point, Piedra> territorio) {
        this.muertas = Set.copyOf(muertas);
        this.territorio = Map.copyOf(territorio);
        repaint();
    }

    /**
     * Marca con un anillo verde la jugada que aconseja la IA.
     *
     * @param pista la intersección, o null para quitar la marca
     */
    public void setPista(Point pista) {
        this.pista = pista;
        repaint();
    }

    /**
     * Muestra el territorio estimado: en cada casilla vacía, un cuadrado del color de quien la
     * acabará teniendo, más opaco cuanto más seguro; y sobre las piedras que probablemente
     * acaben capturadas, un cuadradito del color del rival.
     *
     * @param propiedad [x][y] de -1 (blancas) a +1 (negras), o null para dejar de mostrarlo
     */
    public void setPropiedad(double[][] propiedad) {
        this.propiedad = propiedad;
        repaint();
    }

    /** Deja de mostrar el recuento (por ejemplo, si la partida se reanuda). */
    public void quitarRecuento() {
        this.muertas = Set.of();
        this.territorio = Map.of();
        repaint();
    }

    /** Swing lo llama cada vez que hay que dibujar el panel. Nunca se llama a mano: se usa repaint(). */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);   // pinta el fondo
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        calcularGeometria();
        Board b = estado.getTablero();
        int n = b.getTamano();
        dibujarMadera(g2, n);
        dibujarLineas(g2, n);
        dibujarHoshi(g2, n);
        dibujarCoordenadas(g2, n);
        dibujarTerritorio(g2);
        dibujarPropiedad(g2, b, false);
        dibujarPiedras(g2, b);
        dibujarPropiedad(g2, b, true);
        dibujarUltimaJugada(g2, b);
        dibujarPista(g2);
        dibujarFantasma(g2, b);
        g2.dispose();
    }

    /** Calcula el tamaño de casilla y dónde empieza el tablero según el tamaño actual del panel. */
    private void calcularGeometria() {
        int n = estado.getTablero().getTamano();
        int lado = Math.min(getWidth(), getHeight());
        celda = Math.max(1, lado / (n + 1));   // n-1 huecos entre líneas + 1 casilla de margen a cada lado
        origenX = (getWidth() - celda * (n - 1)) / 2;
        origenY = (getHeight() - celda * (n - 1)) / 2;
    }

    /** Píxel horizontal de la columna x. */
    private int aPixelX(int x) {
        return origenX + x * celda;
    }

    /** Píxel vertical de la fila y. */
    private int aPixelY(int y) {
        return origenY + y * celda;
    }

    /** Intersección más cercana a un píxel, o null si cae fuera del tablero. */
    private Point aPunto(int px, int py) {
        calcularGeometria();
        int x = Math.round((px - origenX) / (float) celda);
        int y = Math.round((py - origenY) / (float) celda);
        Point p = new Point(x, y);
        return estado.getTablero().dentro(p) ? p : null;
    }

    /** Guarda la intersección bajo el ratón y repinta solo si ha cambiado. */
    private void actualizarRaton(Point p) {
        if (!Objects.equals(p, raton)) {
            raton = p;
            repaint();
        }
    }

    private void dibujarMadera(Graphics2D g2, int n) {
        int x0 = origenX - celda;
        int y0 = origenY - celda;
        int lado = celda * (n + 1);
        g2.setPaint(new GradientPaint(x0, y0, MADERA_CLARA, x0 + lado, y0 + lado, MADERA_OSCURA));
        g2.fillRoundRect(x0, y0, lado, lado, celda / 3, celda / 3);
    }

    private void dibujarLineas(Graphics2D g2, int n) {
        g2.setColor(LINEAS);
        g2.setStroke(new BasicStroke(Math.max(1f, celda / 30f)));
        int fin = celda * (n - 1);
        for (int i = 0; i < n; i++) {
            g2.drawLine(aPixelX(i), origenY, aPixelX(i), origenY + fin);   // vertical
            g2.drawLine(origenX, aPixelY(i), origenX + fin, aPixelY(i));   // horizontal
        }
    }

    /** Puntos de referencia (hoshi): esquinas a 3 líneas del borde (2 en tableros pequeños) y centro. */
    private void dibujarHoshi(Graphics2D g2, int n) {
        if (n < 7) {
            return;
        }
        int d = n >= 13 ? 3 : 2;
        int[] lineas = (n % 2 == 1 && n >= 15)
                ? new int[] {d, n / 2, n - 1 - d}   // 19x19: 9 puntos
                : new int[] {d, n - 1 - d};         // 9x9 y 13x13: 4 esquinas (+ centro abajo)
        int r = Math.max(2, celda / 9);
        g2.setColor(LINEAS);
        for (int x : lineas) {
            for (int y : lineas) {
                g2.fillOval(aPixelX(x) - r, aPixelY(y) - r, 2 * r, 2 * r);
            }
        }
        if (n % 2 == 1) {
            g2.fillOval(aPixelX(n / 2) - r, aPixelY(n / 2) - r, 2 * r, 2 * r);
        }
    }

    /** Letras arriba y abajo, números a izquierda y derecha (el 1 abajo, como en un tablero real). */
    private void dibujarCoordenadas(Graphics2D g2, int n) {
        g2.setColor(LINEAS);
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, celda * 3 / 10)));
        int distancia = celda * 7 / 10;
        int ultima = n - 1;
        for (int i = 0; i < n; i++) {
            String letra = String.valueOf(LETRAS.charAt(i));
            String numero = String.valueOf(n - i);
            textoCentrado(g2, letra, aPixelX(i), aPixelY(0) - distancia);
            textoCentrado(g2, letra, aPixelX(i), aPixelY(ultima) + distancia);
            textoCentrado(g2, numero, aPixelX(0) - distancia, aPixelY(i));
            textoCentrado(g2, numero, aPixelX(ultima) + distancia, aPixelY(i));
        }
    }

    /** Escribe un texto con su centro en (cx, cy). */
    private void textoCentrado(Graphics2D g2, String texto, int cx, int cy) {
        FontMetrics fm = g2.getFontMetrics();
        int x = cx - fm.stringWidth(texto) / 2;
        int y = cy + (fm.getAscent() - fm.getDescent()) / 2;
        g2.drawString(texto, x, y);
    }

    /** Cuadradito del color del dueño en cada casilla de territorio. */
    private void dibujarTerritorio(Graphics2D g2) {
        int lado = Math.max(4, celda * 2 / 5);
        g2.setStroke(new BasicStroke(1f));
        for (Point p : territorio.keySet()) {
            Piedra dueno = territorio.get(p);
            int x = aPixelX(p.getX()) - lado / 2;
            int y = aPixelY(p.getY()) - lado / 2;
            g2.setColor(dueno == Piedra.NEGRA ? Color.BLACK : Color.WHITE);
            g2.fillRect(x, y, lado, lado);
            if (dueno == Piedra.BLANCA) {
                g2.setColor(Color.GRAY);
                g2.drawRect(x, y, lado, lado);
            }
        }
    }

    /**
     * El mapa de propiedad: en las casillas vacías (antes de las piedras) o sobre las piedras que
     * acabarían siendo del rival (después).
     */
    private void dibujarPropiedad(Graphics2D g2, Board b, boolean sobrePiedras) {
        if (propiedad == null || propiedad.length != b.getTamano()) {
            return;
        }
        for (int x = 0; x < b.getTamano(); x++) {
            for (int y = 0; y < b.getTamano(); y++) {
                double v = propiedad[x][y];
                Piedra piedra = b.get(x, y);
                Piedra dueno = v > 0 ? Piedra.NEGRA : Piedra.BLANCA;
                boolean pintar = sobrePiedras ? piedra != Piedra.VACIA && piedra != dueno && Math.abs(v) >= 0.5
                        : piedra == Piedra.VACIA && Math.abs(v) >= PROPIEDAD_MINIMA;
                if (!pintar) {
                    continue;
                }
                int lado = sobrePiedras ? Math.max(4, celda / 3) : Math.max(4, (int) (celda * 0.55 * Math.abs(v)));
                int alfa = sobrePiedras ? 230 : (int) (90 + 120 * Math.abs(v));
                Color base = dueno == Piedra.NEGRA ? Color.BLACK : Color.WHITE;
                g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.min(255, alfa)));
                g2.fillRect(aPixelX(x) - lado / 2, aPixelY(y) - lado / 2, lado, lado);
            }
        }
    }

    /** Anillo verde en la jugada aconsejada. */
    private void dibujarPista(Graphics2D g2) {
        if (pista == null || !estado.getTablero().dentro(pista)) {
            return;
        }
        int r = Math.max(4, celda * 2 / 5);
        g2.setColor(PISTA);
        g2.setStroke(new BasicStroke(Math.max(2f, celda / 10f)));
        g2.drawOval(aPixelX(pista.getX()) - r, aPixelY(pista.getY()) - r, 2 * r, 2 * r);
    }

    /** Piedras del tablero. Las marcadas como muertas salen semitransparentes y con una X roja. */
    private void dibujarPiedras(Graphics2D g2, Board b) {
        int n = b.getTamano();
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                Piedra color = b.get(x, y);
                if (color == Piedra.VACIA) {
                    continue;
                }
                if (muertas.contains(new Point(x, y))) {
                    pintarPiedra(g2, x, y, color, 0.45f);
                    dibujarCruz(g2, x, y);
                } else {
                    pintarPiedra(g2, x, y, color, 1f);
                }
            }
        }
    }

    /**
     * Dibuja una piedra con sombra y un degradado que simula el brillo.
     *
     * @param opacidad 1 = opaca; valores menores para piedras muertas o la fantasma
     */
    private void pintarPiedra(Graphics2D g2, int x, int y, Piedra color, float opacidad) {
        int cx = aPixelX(x);
        int cy = aPixelY(y);
        int r = Math.max(2, celda * 47 / 100);
        int desplazamiento = Math.max(1, celda / 15);

        Graphics2D g = (Graphics2D) g2.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacidad));

        // Sombra, un poco desplazada hacia abajo a la derecha
        g.setColor(SOMBRA);
        g.fillOval(cx - r + desplazamiento, cy - r + desplazamiento, 2 * r, 2 * r);

        // Cuerpo: degradado circular con el brillo arriba a la izquierda
        Color brillo = color == Piedra.NEGRA ? new Color(110, 110, 110) : Color.WHITE;
        Color base = color == Piedra.NEGRA ? new Color(15, 15, 15) : new Color(200, 200, 195);
        g.setPaint(new RadialGradientPaint(cx - r / 3f, cy - r / 3f, r * 1.3f,
                new float[] {0f, 1f}, new Color[] {brillo, base}));
        g.fillOval(cx - r, cy - r, 2 * r, 2 * r);

        // Borde fino en las blancas para que no se pierdan sobre la madera clara
        if (color == Piedra.BLANCA) {
            g.setColor(new Color(150, 150, 150));
            g.setStroke(new BasicStroke(1f));
            g.drawOval(cx - r, cy - r, 2 * r, 2 * r);
        }
        g.dispose();
    }

    /** X roja sobre una piedra muerta. */
    private void dibujarCruz(Graphics2D g2, int x, int y) {
        int cx = aPixelX(x);
        int cy = aPixelY(y);
        int t = celda / 4;
        g2.setColor(MARCA_MUERTA);
        g2.setStroke(new BasicStroke(Math.max(2f, celda / 15f)));
        g2.drawLine(cx - t, cy - t, cx + t, cy + t);
        g2.drawLine(cx - t, cy + t, cx + t, cy - t);
    }

    /** Círculo del color contrario sobre la última piedra jugada (no se marca si está muerta). */
    private void dibujarUltimaJugada(Graphics2D g2, Board b) {
        Point u = estado.getUltimaJugada();
        if (u == null || !b.dentro(u) || b.get(u) == Piedra.VACIA || muertas.contains(u)) {
            return;
        }
        int r = Math.max(3, celda / 5);
        g2.setColor(b.get(u) == Piedra.NEGRA ? Color.WHITE : Color.BLACK);
        g2.setStroke(new BasicStroke(Math.max(1.5f, celda / 18f)));
        g2.drawOval(aPixelX(u.getX()) - r, aPixelY(u.getY()) - r, 2 * r, 2 * r);
    }

    /** Piedra semitransparente bajo el ratón, solo sobre intersecciones vacías. */
    private void dibujarFantasma(Graphics2D g2, Board b) {
        if (raton == null || colorFantasma == Piedra.VACIA || !b.dentro(raton) || b.get(raton) != Piedra.VACIA) {
            return;
        }
        pintarPiedra(g2, raton.getX(), raton.getY(), colorFantasma, 0.5f);
    }
    /**
     * Nombre de una intersección tal como aparece en los bordes del tablero:
     * letra de la columna (sin la I) y número de la fila contando desde abajo.
     *
     * @param p      la intersección
     * @param tamano el tamaño del tablero
     * @return por ejemplo "D4" o "Q16"
     */
    public static String nombreCasilla(Point p, int tamano) {
        return LETRAS.charAt(p.getX()) + String.valueOf(tamano - p.getY());
    }

    // Getters
    public GameState getEstado() {
        return estado;
    }
}