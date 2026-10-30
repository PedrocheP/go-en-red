package es.uclm.go.client.gui;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.Piedra;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
/**
 * Ventana de inicio de sesión del cliente: servidor, puerto, nombre y contraseña.
 * Si el nombre no existe, el servidor creará la cuenta; si la contraseña no coincide, avisará del error.
 */
public final class LoginFrame extends JFrame {

    // Constantes
    private static final String SERVIDOR_POR_DEFECTO = "localhost";
    private static final int PUERTO_POR_DEFECTO = 5000;
    private static final int PUERTO_MAXIMO = 65535;
    private static final int LONGITUD_MAXIMA_NOMBRE = 20;
    private static final String SEPARADOR = "|";   // el protocolo separa los campos con este carácter

    // Atributos
    private final JTextField txtServidor = Tema.campo(new JTextField(SERVIDOR_POR_DEFECTO));
    private final JTextField txtPuerto = Tema.campo(new JTextField(String.valueOf(PUERTO_POR_DEFECTO), 5));
    private final JTextField txtNombre = Tema.campo(new JTextField());
    private final JPasswordField txtContrasena = Tema.campo(new JPasswordField());
    private final JLabel lblError = Tema.texto(" ", Tema.NORMAL);
    private final JButton btnEntrar = Tema.boton("Entrar", Tema.BOTON_VERDE);

    // Constructores
    public LoginFrame() {
        super("Go en red - Entrar");
        setContentPane(crearContenido());
        btnEntrar.addActionListener(e -> entrar());
        getRootPane().setDefaultButton(btnEntrar);   // pulsar Intro equivale a pulsar Entrar

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(420, 580);
        setResizable(false);
        setLocationRelativeTo(null);   // centrada en la pantalla
    }

    // Metodos
    /** Punto de entrada del cliente: abre la ventana de login en el hilo de Swing. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }

    /** Muestra un error en rojo debajo del formulario (por ejemplo, LOGIN_ERROR del servidor). */
    public void mostrarError(String texto) {
        lblError.setForeground(Tema.ERROR);
        lblError.setText(centrado(texto));
    }

    /** Borra el mensaje de error. */
    public void limpiarError() {
        lblError.setText(" ");   // un espacio, para que la ventana no cambie de altura
    }

    /** Contenido de la ventana: logo, título, tarjeta con los campos, mensaje y botón. */
    private JPanel crearContenido() {
        JPanel raiz = new JPanel();
        raiz.setLayout(new BoxLayout(raiz, BoxLayout.Y_AXIS));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(28, 36, 28, 36));

        // Logo: una piedra negra y una blanca, un poco montadas
        JPanel logo = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        logo.setOpaque(false);
        JLabel blanca = new JLabel(new IconoPiedra(Piedra.BLANCA, 46));
        blanca.setBorder(new EmptyBorder(0, -12, 0, 0));
        logo.add(new JLabel(new IconoPiedra(Piedra.NEGRA, 46)));
        logo.add(blanca);
        logo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));

        JLabel titulo = Tema.texto("Go en red", Tema.TITULO.deriveFont(30f));
        JLabel subtitulo = Tema.texto("Inicia sesión para jugar", Tema.NORMAL);
        subtitulo.setForeground(Tema.TEXTO_SUAVE);

        // Servidor y puerto en la misma fila
        JPanel conexion = new JPanel(new BorderLayout(10, 0));
        conexion.setOpaque(false);
        conexion.add(txtServidor, BorderLayout.CENTER);
        conexion.add(txtPuerto, BorderLayout.EAST);

        JLabel nota = Tema.texto("<html><div style='width:230px'>Si el nombre no existe, "
                + "se crea una cuenta nueva con esa contraseña.</div></html>", Tema.NORMAL.deriveFont(12f));
        nota.setForeground(Tema.TEXTO_SUAVE);

        Tarjeta formulario = new Tarjeta();
        formulario.setBorder(new EmptyBorder(16, 18, 18, 18));
        formulario.add(aIzquierda(Tema.encabezado("Servidor y puerto")));
        formulario.add(Box.createVerticalStrut(6));
        formulario.add(aIzquierda(conexion));
        formulario.add(Box.createVerticalStrut(14));
        formulario.add(aIzquierda(Tema.encabezado("Nombre")));
        formulario.add(Box.createVerticalStrut(6));
        formulario.add(aIzquierda(txtNombre));
        formulario.add(Box.createVerticalStrut(14));
        formulario.add(aIzquierda(Tema.encabezado("Contraseña")));
        formulario.add(Box.createVerticalStrut(6));
        formulario.add(aIzquierda(txtContrasena));
        formulario.add(Box.createVerticalStrut(10));
        formulario.add(aIzquierda(nota));

        btnEntrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, btnEntrar.getPreferredSize().height + 4));
        for (JComponent c : new JComponent[] {logo, titulo, subtitulo, formulario, lblError, btnEntrar}) {
            c.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        }

        raiz.add(logo);
        raiz.add(Box.createVerticalStrut(10));
        raiz.add(titulo);
        raiz.add(subtitulo);
        raiz.add(Box.createVerticalStrut(22));
        raiz.add(formulario);
        raiz.add(Box.createVerticalStrut(12));
        raiz.add(lblError);
        raiz.add(Box.createVerticalGlue());
        raiz.add(btnEntrar);
        return raiz;
    }

    /** Alinea un componente a la izquierda y le deja ocupar todo el ancho disponible. */
    private static JComponent aIzquierda(JComponent c) {
        c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    /** Se ejecuta al pulsar Entrar (o Intro): valida los datos y, si están bien, continúa. */
    private void entrar() {
        String error = validar();
        if (!error.isEmpty()) {
            mostrarError(error);
            return;
        }
        limpiarError();
        continuar();
    }

    /**
     * Comprueba los datos antes de enviarlos al servidor.
     *
     * @return el mensaje de error, o una cadena vacía si todo está bien
     */
    private String validar() {
        if (getServidor().isEmpty()) {
            return "Escribe la dirección del servidor.";
        }
        if (getPuerto() < 0) {
            return "El puerto debe ser un número entre 1 y " + PUERTO_MAXIMO + ".";
        }
        if (getNombre().isEmpty()) {
            return "Escribe tu nombre de jugador.";
        }
        if (getNombre().length() > LONGITUD_MAXIMA_NOMBRE) {
            return "El nombre puede tener como máximo " + LONGITUD_MAXIMA_NOMBRE + " caracteres.";
        }
        if (getNombre().contains(SEPARADOR) || new String(getContrasena()).contains(SEPARADOR)) {
            return "El nombre y la contraseña no pueden contener el carácter " + SEPARADOR;
        }
        if (getContrasena().length == 0) {
            return "Escribe tu contraseña.";
        }
        return "";
    }

    /** Datos correctos: abre la sala. En la Pr.4, antes de esto, se conectará con el servidor. */
    private void continuar() {
        new SalaFrame(getNombre(), getServidor(), getPuerto()).setVisible(true);
        dispose();   // cierra el login
    }

    /** HTML centrado y con ancho fijo para que los mensajes largos se partan en varias líneas. */
    private static String centrado(String texto) {
        return "<html><div style='text-align:center;width:230px'>" + texto + "</div></html>";
    }

    // Getters
    public String getServidor() {
        return txtServidor.getText().trim();
    }

    /** Puerto escrito por el usuario, o -1 si no es un número entre 1 y 65535. */
    public int getPuerto() {
        try {
            int puerto = Integer.parseInt(txtPuerto.getText().trim());
            return puerto >= 1 && puerto <= PUERTO_MAXIMO ? puerto : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public String getNombre() {
        return txtNombre.getText().trim();
    }

    /** La contraseña como char[]: así se puede borrar de memoria cuando ya no haga falta. */
    public char[] getContrasena() {
        return txtContrasena.getPassword();
    }
}