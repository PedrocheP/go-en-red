package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * Diálogo con el estilo de la aplicación, en lugar de los JOptionPane de Swing.
 * Es modal: mientras está abierto no se puede usar la ventana de debajo, y los métodos
 * no vuelven hasta que se cierra. Hay que llamarlos desde el hilo de Swing.
 * Intro pulsa el botón principal y Escape cancela.
 */
public final class Dialogo extends JDialog {

    // Constantes
    private static final int ANCHO_TEXTO = 340;
    private static final int ICONO = 28;

    // Atributos
    private boolean aceptado;   // true si se ha pulsado el botón principal

    // Constructores
    /**
     * @param padre      ventana sobre la que se centra (puede estar oculta)
     * @param titulo     título de la ventana y del encabezado
     * @param texto      mensaje; los saltos de línea "\n" se respetan
     * @param textoSi    texto del botón principal
     * @param colorSi    color del botón principal
     * @param textoNo    texto del botón de cancelar, o null si solo hay un botón
     */
    private Dialogo(Window padre, String titulo, String texto, String textoSi, Color colorSi, String textoNo) {
        super(padre, titulo, Dialog.ModalityType.APPLICATION_MODAL);

        JLabel lblTitulo = Tema.texto(titulo, Tema.TITULO.deriveFont(17f));
        lblTitulo.setIcon(new IconoPiedra(Piedra.NEGRA, ICONO));
        lblTitulo.setIconTextGap(12);
        JLabel lblTexto = Tema.texto(html(texto), Tema.NORMAL);
        lblTexto.setBorder(new EmptyBorder(0, ICONO + 12, 0, 0));   // alineado con el título, no con el icono

        JButton btnSi = Tema.boton(textoSi, colorSi);
        btnSi.addActionListener(e -> cerrar(true));
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setOpaque(false);
        if (textoNo != null) {
            JButton btnNo = Tema.boton(textoNo, Tema.BOTON);
            btnNo.addActionListener(e -> cerrar(false));
            botones.add(btnNo);
        }
        botones.add(btnSi);

        JPanel raiz = new JPanel(new BorderLayout(0, 14));
        raiz.setBackground(Tema.FONDO);
        // Un filo claro la separa de la ventana de debajo
        raiz.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Tema.BORDE), new EmptyBorder(18, 20, 16, 20)));
        raiz.add(lblTitulo, BorderLayout.NORTH);
        raiz.add(lblTexto, BorderLayout.CENTER);
        raiz.add(botones, BorderLayout.SOUTH);
        setContentPane(raiz);

        getRootPane().setDefaultButton(btnSi);   // Intro pulsa el botón principal
        getRootPane().registerKeyboardAction(e -> cerrar(false),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);   // la X equivale a cancelar
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                btnSi.requestFocusInWindow();
            }
        });
        setResizable(false);
        pack();
        setMinimumSize(new Dimension(380, getHeight()));
        setLocationRelativeTo(padre);   // centrado sobre la ventana que lo abre
    }

    // Metodos
    /**
     * Muestra un aviso con un único botón "Aceptar" y espera a que se cierre.
     *
     * @param padre  componente de la ventana sobre la que se muestra
     * @param titulo título del aviso
     * @param texto  mensaje ("\n" para saltar de línea)
     */
    public static void avisar(Component padre, String titulo, String texto) {
        new Dialogo(ventanaDe(padre), titulo, texto, "Aceptar", Tema.BOTON, null).setVisible(true);
    }

    /**
     * Pide confirmación con dos botones y espera a que se elija uno.
     * Los botones dicen lo que hacen ("Abandonar" / "Seguir jugando") en vez de "Sí" / "No".
     *
     * @param padre   componente de la ventana sobre la que se muestra
     * @param titulo  título de la pregunta
     * @param texto   mensaje ("\n" para saltar de línea)
     * @param textoSi botón que confirma (en rojo: se usa para acciones que no se pueden deshacer)
     * @param textoNo botón que cancela
     * @return true si se ha pulsado textoSi; false si se ha cancelado (botón, Escape o la X)
     */
    public static boolean confirmar(Component padre, String titulo, String texto, String textoSi, String textoNo) {
        Dialogo d = new Dialogo(ventanaDe(padre), titulo, texto, textoSi, Tema.BOTON_ROJO, textoNo);
        d.setVisible(true);   // se queda aquí hasta que se cierra, porque es modal
        return d.aceptado;
    }

    private void cerrar(boolean respuesta) {
        aceptado = respuesta;
        dispose();
    }

    /** La ventana que contiene al componente (o él mismo si ya es una ventana). */
    private static Window ventanaDe(Component c) {
        if (c == null || c instanceof Window) {
            return (Window) c;
        }
        return SwingUtilities.getWindowAncestor(c);
    }

    /** HTML con ancho máximo para que JLabel parta las líneas largas; "\n" pasa a ser un salto. */
    private static String html(String texto) {
        return "<html><div style='width:" + ANCHO_TEXTO + "px'>" + texto.replace("\n", "<br>") + "</div></html>";
    }
}
