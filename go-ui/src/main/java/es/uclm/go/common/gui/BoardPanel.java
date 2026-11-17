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
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.image.BufferedImage;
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
    private static final Color LINEAS = new Color(40, 30, 20);
    /** Cuánto dura la animación de una piedra que se coloca y la de una que se captura. */
    private static final long DURACION_COLOCAR_MS = 160;
    private static final long DURACION_CAPTURA_MS = 320;
    /** Si cambian más casillas que esto de golpe, no es una jugada (es un salto en una repetición): sin animación. */
    private static final int CAMBIOS_MAXIMOS_ANIMADOS = 40;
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
    private boolean coordenadas = Preferencias.get().isCoordenadas();
    private boolean animar = true;
    /** Piedras recién puestas y cuándo aparecieron (para la animación de caer). */
    private final Map<Point, Long> apariciones = new java.util.HashMap<>();
    /** Piedras recién capturadas, su color y cuándo desaparecieron (para desvanecerlas). */
    private final Map<Point, Piedra> capturadas = new java.util.HashMap<>();
    private final Map<Point, Long> desapariciones = new java.util.HashMap<>();
    /** Repinta mientras haya animaciones; parado el resto del tiempo (no gasta CPU en reposo). */
    private final javax.swing.Timer animador = new javax.swing.Timer(15, e -> pasoDeAnimacion());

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
        Objects.requireNonNull(estado);
        prepararAnimaciones(this.estado.getTablero(), estado.getTablero());
        this.estado = estado;
        repaint();
    }

    /**
     * Compara el tablero que se veía con el nuevo: la piedra nueva "cae" y las que han
     * desaparecido (capturadas) se desvanecen. Un cambio que no es una jugada (saltar en una
     * repetición, empezar otra partida) se pinta de golpe.
     */
    private void prepararAnimaciones(Board antes, Board despues) {
        if (!animar || antes.getTamano() != despues.getTamano()) {
            return;
        }
        int n = despues.getTamano();
        java.util.List<Point> nuevas = new java.util.ArrayList<>();
        java.util.List<Point> quitadas = new java.util.ArrayList<>();
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                Piedra a = antes.get(x, y);
                Piedra d = despues.get(x, y);
                if (a == d) {
                    continue;
                }
                if (d != Piedra.VACIA) {
                    nuevas.add(new Point(x, y));
                }
                if (a != Piedra.VACIA) {
                    quitadas.add(new Point(x, y));
                }
            }
        }
        if (nuevas.size() + quitadas.size() > CAMBIOS_MAXIMOS_ANIMADOS || nuevas.size() > 1) {
            return;   // no es una jugada normal: se pinta sin animación
        }
        long ahora = System.nanoTime();
        for (Point p : nuevas) {
            apariciones.put(p, ahora);
        }
        for (Point p : quitadas) {
            capturadas.put(p, antes.get(p));
            desapariciones.put(p, ahora);
        }
        if (!apariciones.isEmpty() || !capturadas.isEmpty()) {
            animador.start();
        }
    }

    /** Un fotograma: olvida las animaciones acabadas y repinta; si no queda ninguna, para. */
    private void pasoDeAnimacion() {
        long ahora = System.nanoTime();
        apariciones.values().removeIf(t -> (ahora - t) / 1_000_000 > DURACION_COLOCAR_MS);
        desapariciones.entrySet().removeIf(e -> (ahora - e.getValue()) / 1_000_000 > DURACION_CAPTURA_MS);
        capturadas.keySet().retainAll(desapariciones.keySet());
        if (apariciones.isEmpty() && capturadas.isEmpty()) {
            animador.stop();
        }
        repaint();
    }

    /** @return de 0 (acaba de empezar) a 1 (terminada) */
    private static float progreso(long inicioNs, long duracionMs) {
        return Math.min(1f, (System.nanoTime() - inicioNs) / 1_000_000f / duracionMs);
    }

    /** Muestra u oculta las letras y números de los bordes. */
    public void setCoordenadas(boolean visibles) {
        this.coordenadas = visibles;
        repaint();
    }

    /** Activa o desactiva las animaciones (desactivadas, todo cambia de golpe). */
    public void setAnimar(boolean animar) {
        this.animar = animar;
        if (!animar) {
            apariciones.clear();
            capturadas.clear();
            desapariciones.clear();
            animador.stop();
        }
    }

    /** @return true mientras haya alguna animación en marcha */
    public boolean estaAnimando() {
        return animador.isRunning();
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
        if (coordenadas) {
            dibujarCoordenadas(g2, n);
        }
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

    /** La madera, con las esquinas redondeadas y una sombra suave debajo. */
    private void dibujarMadera(Graphics2D g2, int n) {
        int x0 = origenX - celda;
        int y0 = origenY - celda;
        int lado = celda * (n + 1);
        int curva = celda / 3;
        g2.setColor(new Color(0, 0, 0, 60));
        g2.fillRoundRect(x0 + 3, y0 + 5, lado, lado, curva, curva);
        Graphics2D g = (Graphics2D) g2.create();
        g.clip(new java.awt.geom.RoundRectangle2D.Float(x0, y0, lado, lado, curva, curva));
        g.drawImage(AspectoTablero.madera(lado), x0, y0, null);
        g.dispose();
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
        int[] lineas = (n % 2 != 0 && n >= 15)
                ? new int[] {d, n / 2, n - 1 - d}   // 19x19: 9 puntos
                : new int[] {d, n - 1 - d};         // 9x9 y 13x13: 4 esquinas (+ centro abajo)
        int r = Math.max(2, celda / 9);
        g2.setColor(LINEAS);
        for (int x : lineas) {
            for (int y : lineas) {
                g2.fillOval(aPixelX(x) - r, aPixelY(y) - r, 2 * r, 2 * r);
            }
        }
        if (n % 2 != 0) {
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
        for (Map.Entry<Point, Piedra> casilla : territorio.entrySet()) {
            Point p = casilla.getKey();
            Piedra dueno = casilla.getValue();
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
        // Las capturadas se desvanecen encogiendo un poco
        for (Map.Entry<Point, Piedra> e : capturadas.entrySet()) {
            Long inicio = desapariciones.get(e.getKey());
            if (inicio != null && b.get(e.getKey()) == Piedra.VACIA) {
                float t = progreso(inicio, DURACION_CAPTURA_MS);
                pintarPiedra(g2, e.getKey().getX(), e.getKey().getY(), e.getValue(), 1 - t, 1 - 0.15f * t);
            }
        }
        int n = b.getTamano();
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                Piedra color = b.get(x, y);
                if (color == Piedra.VACIA) {
                    continue;
                }
                Point p = new Point(x, y);
                Long aparecio = apariciones.get(p);
                if (muertas.contains(p)) {
                    pintarPiedra(g2, x, y, color, 0.45f);
                    dibujarCruz(g2, x, y);
                } else if (aparecio != null) {
                    // Cae: empieza un poco más grande y algo transparente, y se asienta
                    float t = progreso(aparecio, DURACION_COLOCAR_MS);
                    float suave = 1 - (1 - t) * (1 - t);
                    pintarPiedra(g2, x, y, color, 0.55f + 0.45f * suave, 1.22f - 0.22f * suave);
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
        pintarPiedra(g2, x, y, color, opacidad, 1f);
    }

    /**
     * Dibuja una piedra copiando su imagen ya preparada (AspectoTablero), con su sombra.
     *
     * @param opacidad 1 = opaca; menos para piedras muertas, la fantasma o las animaciones
     * @param escala   1 = su tamaño; otros valores solo durante las animaciones
     */
    private void pintarPiedra(Graphics2D g2, int x, int y, Piedra color, float opacidad, float escala) {
        if (opacidad <= 0) {
            return;
        }
        int r = Math.max(2, celda * 48 / 100);
        BufferedImage sprite = AspectoTablero.piedra(color, r);
        int c = AspectoTablero.centroSprite(r);
        Graphics2D g = (Graphics2D) g2.create();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, opacidad)));
        if (escala == 1f) {
            g.drawImage(sprite, aPixelX(x) - c, aPixelY(y) - c, null);
        } else {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int ancho = Math.round(sprite.getWidth() * escala);
            int centro = Math.round(c * escala);
            g.drawImage(sprite, aPixelX(x) - centro, aPixelY(y) - centro, ancho, ancho, null);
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
