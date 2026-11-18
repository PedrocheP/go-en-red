package es.uclm.go.common.gui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;

/**
 * Colores, letras y componentes con el estilo común de todas las ventanas del juego
 * (tonos de madera oscura, a juego con el tablero).
 */
public final class Tema {

    // Constantes
    public static final Color FONDO = new Color(45, 34, 27);
    public static final Color TARJETA = new Color(68, 52, 41);
    public static final Color TEXTO = new Color(242, 230, 208);
    public static final Color TEXTO_SUAVE = new Color(190, 168, 136);
    public static final Color BOTON = new Color(120, 92, 66);
    public static final Color BOTON_VERDE = new Color(86, 128, 74);
    public static final Color BOTON_ROJO = new Color(150, 64, 52);
    public static final Color BOTON_APAGADO = new Color(78, 64, 54);
    public static final Color CAMPO = new Color(36, 27, 21);
    public static final Color BORDE = new Color(105, 84, 64);
    public static final Color SELECCION = new Color(140, 106, 62);
    public static final Color OK = new Color(120, 190, 100);
    public static final Color ERROR = new Color(230, 120, 100);
    public static final Font TITULO = new Font(Font.SANS_SERIF, Font.BOLD, 20);
    public static final Font NORMAL = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
    public static final Font PEQUENA = new Font(Font.SANS_SERIF, Font.BOLD, 11);
    /** Grosor de las barras de desplazamiento, en píxeles. */
    private static final int GROSOR_BARRA = 10;

    // Constructores
    private Tema() { }

    // Metodos
    /** Botón plano con el color indicado. */
    public static JButton boton(String texto, Color color) {
        JButton b = new JButton(texto);
        b.setBackground(color);
        b.setForeground(TEXTO);
        b.setFont(NORMAL.deriveFont(Font.BOLD));
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Botón que parece un enlace: texto pequeño y suave, sin fondo ni borde. */
    public static JButton enlace(String texto) {
        JButton b = new JButton(texto);
        b.setFont(NORMAL.deriveFont(12f));
        b.setForeground(TEXTO_SUAVE);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    /** Etiqueta pequeña en mayúsculas para titular cada tarjeta ("TURNO", "CAPTURAS"...). */
    public static JLabel encabezado(String texto) {
        JLabel l = new JLabel(texto.toUpperCase());
        l.setFont(PEQUENA);
        l.setForeground(TEXTO_SUAVE);
        return l;
    }

    /** Etiqueta de texto normal en color claro. */
    public static JLabel texto(String texto, Font fuente) {
        JLabel l = new JLabel(texto);
        l.setFont(fuente);
        l.setForeground(TEXTO);
        return l;
    }

    /** Da estilo oscuro a un campo de texto (también sirve para JPasswordField). */
    public static <T extends JTextField> T campo(T c) {
        c.setBackground(CAMPO);
        c.setForeground(TEXTO);
        c.setCaretColor(TEXTO);
        c.setFont(NORMAL);
        c.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE), BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        return c;
    }

    /** Da estilo oscuro a una tabla y la mete en un panel con barra de desplazamiento. */
    public static JScrollPane tabla(JTable t) {
        t.setBackground(CAMPO);
        t.setForeground(TEXTO);
        t.setFont(NORMAL);
        t.setRowHeight(26);
        t.setGridColor(TARJETA);
        t.setSelectionBackground(SELECCION);
        t.setSelectionForeground(TEXTO);
        t.setFillsViewportHeight(true);
        JTableHeader h = t.getTableHeader();
        h.setBackground(TARJETA);
        h.setForeground(TEXTO_SUAVE);
        h.setFont(PEQUENA);
        h.setReorderingAllowed(false);
        DefaultTableCellRenderer cabecera = new DefaultTableCellRenderer();
        cabecera.setBackground(TARJETA);
        cabecera.setForeground(TEXTO_SUAVE);
        cabecera.setFont(PEQUENA);
        cabecera.setHorizontalAlignment(SwingConstants.LEFT);
        h.setDefaultRenderer(cabecera);   // cabeceras planas, sin los bordes grises de Swing
        JScrollPane sp = desplazamiento(t);
        JPanel esquina = new JPanel();   // hueco junto a la cabecera, encima de la barra vertical
        esquina.setBackground(TARJETA);
        sp.setCorner(JScrollPane.UPPER_RIGHT_CORNER, esquina);
        return sp;
    }

    /** Da estilo oscuro a una lista y la mete en un panel con barra de desplazamiento. */
    public static JScrollPane lista(JList<?> l) {
        l.setBackground(CAMPO);
        l.setForeground(TEXTO);
        l.setFont(NORMAL);
        l.setFixedCellHeight(26);
        l.setSelectionBackground(SELECCION);
        l.setSelectionForeground(TEXTO);
        return desplazamiento(l);
    }


    /**
     * Mete un componente (área de texto, tabla, lista...) en un panel con barras de
     * desplazamiento oscuras y el borde de siempre.
     */
    public static JScrollPane desplazamiento(JComponent contenido) {
        JScrollPane sp = new JScrollPane(contenido);
        sp.setBorder(BorderFactory.createLineBorder(BORDE));
        sp.getViewport().setBackground(CAMPO);
        decorarBarras(sp);
        return sp;
    }

    /** Da estilo oscuro a un desplegable: flecha propia y lista desplegada con barra oscura. */
    public static <T> JComboBox<T> combo(JComboBox<T> c) {
        c.setUI(new ComboOscuro());   // primero el UI: al cambiarlo, Swing vuelve a poner sus colores
        c.setBackground(CAMPO);
        c.setForeground(TEXTO);
        c.setFont(NORMAL);
        c.setBorder(BorderFactory.createLineBorder(BORDE));
        return c;
    }


    /**
     * Da estilo oscuro a una casilla de verificación: cuadro oscuro dibujado a mano (con su
     * marca ✓ cuando está elegida), texto claro y sin el recuadro del foco.
     */
    public static JCheckBox casilla(JCheckBox c) {
        c.setOpaque(false);
        c.setForeground(TEXTO);
        c.setFont(NORMAL.deriveFont(13f));
        c.setFocusPainted(false);
        c.setIconTextGap(8);
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        c.setIcon(new IconoCasilla());   // el mismo icono dibuja todos los estados
        c.setRolloverEnabled(true);
        return c;
    }

    /** Pone la barra oscura en las dos barras del panel y oscurece la esquina donde se cruzan. */
    private static void decorarBarras(JScrollPane sp) {
        JScrollBar vertical = sp.getVerticalScrollBar();
        vertical.setUI(new BarraOscura());
        vertical.setPreferredSize(new Dimension(GROSOR_BARRA, 0));
        JScrollBar horizontal = sp.getHorizontalScrollBar();
        if (horizontal != null) {   // la lista desplegada de un combobox no tiene barra horizontal
            horizontal.setUI(new BarraOscura());
            horizontal.setPreferredSize(new Dimension(0, GROSOR_BARRA));
        }
        JPanel esquina = new JPanel();
        esquina.setBackground(CAMPO);
        sp.setCorner(JScrollPane.LOWER_RIGHT_CORNER, esquina);
    }

    // Clases auxiliares
    /**
     * Dibuja una barra de desplazamiento con los colores del tema: carril oscuro, barra
     * redondeada que se aclara al pasar el ratón o arrastrarla, y sin flechas en los extremos.
     */
    private static final class BarraOscura extends BasicScrollBarUI {

        @Override
        protected void configureScrollBarColors() {
            trackColor = CAMPO;
            thumbColor = BORDE;
        }

        @Override
        protected Dimension getMinimumThumbSize() {
            return new Dimension(30, 30);   // aunque haya mucho contenido, la barra se puede coger
        }

        @Override
        protected JButton createDecreaseButton(int orientacion) {
            return botonInvisible();
        }

        @Override
        protected JButton createIncreaseButton(int orientacion) {
            return botonInvisible();
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(CAMPO);
            g.fillRect(r.x, r.y, r.width, r.height);
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();   // copia: así no se estropea el Graphics de Swing
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isDragging || isThumbRollover() ? SELECCION : BORDE);
            g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, GROSOR_BARRA - 4, GROSOR_BARRA - 4);
            g2.dispose();
        }

        /** Botón de tamaño cero, en lugar de las flechas de los extremos. */
        private static JButton botonInvisible() {
            JButton b = new JButton();
            Dimension cero = new Dimension(0, 0);
            b.setPreferredSize(cero);
            b.setMinimumSize(cero);
            b.setMaximumSize(cero);
            return b;
        }
    }

    /**
     * Cuadro de una casilla de verificación: oscuro con borde, más claro al pasar el ratón,
     * con una marca ✓ si está elegida y apagado si está desactivada.
     */
    private static final class IconoCasilla implements Icon {

        // Constantes
        private static final int LADO = 18;

        // Metodos
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            AbstractButton b = (AbstractButton) c;
            boolean activa = b.isEnabled();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(CAMPO);
            g2.fillRoundRect(x, y, LADO - 1, LADO - 1, 6, 6);
            g2.setColor(!activa ? BOTON_APAGADO : b.getModel().isRollover() ? SELECCION : BORDE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(x, y, LADO - 1, LADO - 1, 6, 6);
            if (b.isSelected()) {
                g2.setColor(activa ? OK : TEXTO_SUAVE);
                g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(new int[] {x + 4, x + 7, x + 13}, new int[] {y + 9, y + 12, y + 5}, 3);   // ✓
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return LADO;
        }

        @Override
        public int getIconHeight() {
            return LADO;
        }
    }

    /**
     * Desplegable con flecha dibujada a mano y lista desplegada con los colores del tema.
     * Desactivado se queda oscuro, con el texto apagado (Swing lo pondría gris claro).
     */
    private static final class ComboOscuro extends BasicComboBoxUI {

        @Override
        public void paintCurrentValueBackground(Graphics g, Rectangle r, boolean conFoco) {
            if (comboBox.isEnabled()) {
                super.paintCurrentValueBackground(g, r, conFoco);
            } else {
                g.setColor(CAMPO);
                g.fillRect(r.x, r.y, r.width, r.height);
            }
        }

        @Override
        public void paintCurrentValue(Graphics g, Rectangle r, boolean conFoco) {
            if (comboBox.isEnabled()) {
                super.paintCurrentValue(g, r, conFoco);
                return;
            }
            Object elegido = comboBox.getSelectedItem();
            if (elegido != null) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(comboBox.getFont());
                g2.setColor(BORDE);
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(elegido.toString(), r.x + 2, r.y + (r.height - fm.getHeight()) / 2 + fm.getAscent());
                g2.dispose();
            }
        }

        @Override
        protected JButton createArrowButton() {
            JButton flecha = new JButton() {
                @Override
                protected void paintComponent(Graphics g) {
                    g.setColor(CAMPO);
                    g.fillRect(0, 0, getWidth(), getHeight());
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(TEXTO_SUAVE);
                    int x = getWidth() / 2;
                    int y = getHeight() / 2;
                    g2.fillPolygon(new int[] {x - 5, x + 5, x}, new int[] {y - 2, y - 2, y + 4}, 3);   // triángulo ▼
                    g2.dispose();
                }
            };
            flecha.setBorder(BorderFactory.createEmptyBorder());
            flecha.setFocusPainted(false);
            flecha.setContentAreaFilled(false);
            flecha.setPreferredSize(new Dimension(26, 0));
            return flecha;
        }

        @Override
        protected ComboPopup createPopup() {
            BasicComboPopup popup = new BasicComboPopup(comboBox) {
                @Override
                protected JScrollPane createScroller() {
                    JScrollPane sp = super.createScroller();
                    decorarBarras(sp);
                    return sp;
                }

                @Override
                protected void configureList() {
                    super.configureList();
                    list.setBackground(CAMPO);
                    list.setForeground(TEXTO);
                    list.setSelectionBackground(SELECCION);
                    list.setSelectionForeground(TEXTO);
                }
            };
            popup.setBorder(BorderFactory.createLineBorder(BORDE));
            return popup;
        }
    }
}
