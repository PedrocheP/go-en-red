package es.uclm.go.common.gui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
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
        JScrollPane sp = new JScrollPane(t);
        sp.setBorder(BorderFactory.createLineBorder(BORDE));
        sp.getViewport().setBackground(CAMPO);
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
        JScrollPane sp = new JScrollPane(l);
        sp.setBorder(BorderFactory.createLineBorder(BORDE));
        return sp;
    }

    /** Da estilo oscuro a un desplegable. */
    public static <T> JComboBox<T> combo(JComboBox<T> c) {
        c.setBackground(CAMPO);
        c.setForeground(TEXTO);
        c.setFont(NORMAL);
        return c;
    }
}