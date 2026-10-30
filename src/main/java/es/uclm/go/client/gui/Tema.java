package es.uclm.go.client.gui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;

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
}