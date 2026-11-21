package es.uclm.go.client.gui;
import es.uclm.go.common.gui.IconoPrograma;
import es.uclm.go.common.gui.AcercaDe;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.client.AlmacenHuellas;
import es.uclm.go.client.Conexion;
import es.uclm.go.client.HuellaCambiadaException;
import es.uclm.go.client.ServidorPorDefecto;
import es.uclm.go.common.gui.Dialogo;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.VersionPrograma;
import es.uclm.go.common.protocol.Protocol.Comando;
import javax.net.ssl.SSLException;
import java.io.IOException;
import java.util.List;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
/**
 * Ventana de inicio de sesión del cliente: servidor, puerto, nombre y contraseña, y si la
 * conexión va cifrada (TLS; el servidor tiene que tenerlo activado).
 * Al pulsar Entrar se conecta (en un hilo aparte, para no congelar la ventana) y envía LOGIN.
 * Si el nombre no existe, el servidor crea la cuenta; si la contraseña no coincide, avisa del error.
 * También permite jugar contra la IA en este ordenador, sin servidor.
 */
public final class LoginFrame extends JFrame implements PantallaCliente {

    // Constantes
    private static final ServidorPorDefecto PROPUESTO = ServidorPorDefecto.cargar();
    private static final int PUERTO_MAXIMO = 65535;
    /** Komi de las partidas contra la IA. */
    private static final double KOMI_IA = 7.5;
    /** Las huellas de los certificados de los servidores se recuerdan en las preferencias. */
    static final AlmacenHuellas HUELLAS = new AlmacenHuellas() {
        @Override
        public String huella(String servidor) {
            return Preferencias.get().getHuella(servidor);
        }

        @Override
        public void guardar(String servidor, String huella) {
            Preferencias.get().setHuella(servidor, huella);
        }
    };

    // Atributos
    // Se rellenan con lo de la última vez que se entró (sin la contraseña, que nunca se guarda)
    private final JTextField txtServidor =
            Tema.campo(new JTextField(Preferencias.get().getServidor(PROPUESTO.servidor())));
    private final JTextField txtPuerto = Tema.campo(new JTextField(
            String.valueOf(Preferencias.get().getPuerto(PROPUESTO.puerto())), 5));
    private final JTextField txtNombre = Tema.campo(new JTextField(Preferencias.get().getNombre()));
    private final JPasswordField txtContrasena = Tema.campo(new JPasswordField());
    private final JCheckBox chkCifrada = Tema.casilla(new JCheckBox("Conexión cifrada (TLS)",
            Preferencias.get().isCifrada(PROPUESTO.cifrada())));
    private final JLabel lblError = Tema.texto(" ", Tema.NORMAL);
    private final JButton btnEntrar = Tema.boton("Entrar", Tema.BOTON_VERDE);
    private final JButton btnContraIA = Tema.boton("Jugar contra la IA (sin servidor)", Tema.BOTON);
    private final JButton btnAcercaDe = Tema.enlace("Versión " + VersionPrograma.get() + "  ·  Acerca de");
    private ClienteGo cliente;   // null hasta que se conecta; vuelve a null si el login falla

    // Constructores
    public LoginFrame() {
        super("Go en red - Entrar");
        IconoPrograma.ponerEn(this);
        setContentPane(crearContenido());
        btnEntrar.addActionListener(e -> entrar());
        btnContraIA.addActionListener(e -> jugarContraIA());
        btnAcercaDe.addActionListener(e -> AcercaDe.mostrar(this));
        getRootPane().setDefaultButton(btnEntrar);   // pulsar Intro equivale a pulsar Entrar

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(420, 660);
        setResizable(false);
        setLocationRelativeTo(null);   // centrada en la pantalla
    }

    // Metodos
    /**
     * Punto de entrada del cliente: abre la ventana de login en el hilo de Swing.
     * Con {@code --version} (o {@code -v}) solo escribe la versión y termina.
     */
    public static void main(String[] args) {
        if (List.of(args).contains("--version") || List.of(args).contains("-v")) {
            System.out.println(VersionPrograma.descripcion());
            return;
        }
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
        formulario.add(Box.createVerticalStrut(4));
        chkCifrada.setToolTipText("Cifra la contraseña y las jugadas. El servidor tiene que tener el TLS activado.");
        formulario.add(aIzquierda(chkCifrada));
        formulario.add(Box.createVerticalStrut(10));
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
        btnContraIA.setMaximumSize(new Dimension(Integer.MAX_VALUE, btnContraIA.getPreferredSize().height));
        for (JComponent c : new JComponent[] {logo, titulo, subtitulo, formulario, lblError, btnEntrar, btnContraIA,
            btnAcercaDe}) {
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
        raiz.add(Box.createVerticalStrut(10));
        raiz.add(btnContraIA);
        raiz.add(Box.createVerticalStrut(8));
        raiz.add(btnAcercaDe);
        return raiz;
    }

    /**
     * Pide las opciones y abre una partida contra la IA en este ordenador. La ventana de login
     * sigue abierta: cerrar la partida no cierra el programa.
     */
    private void jugarContraIA() {
        PartidaIADialog.pedir(this).ifPresent(o -> {
            PartidaLocalFrame partida = new PartidaLocalFrame(o.getTamano(), KOMI_IA,
                    o.getColorJugador().opuesta(), o.getNivel());
            partida.setVisible(true);
        });
    }

    /** Alinea un componente a la izquierda y le deja ocupar todo el ancho disponible. */
    private static JComponent aIzquierda(JComponent c) {
        c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    /**
     * Se ejecuta al pulsar Entrar (o Intro): valida los datos y se conecta en un hilo aparte,
     * porque conectar puede tardar unos segundos y la ventana no debe quedarse congelada.
     */
    private void entrar() {
        String error = validar();
        if (!error.isEmpty()) {
            mostrarError(error);
            return;
        }
        limpiarError();
        setConectando(true);
        String servidor = getServidor();
        int puerto = getPuerto();
        String nombre = getNombre();
        String contrasena = new String(getContrasena());
        AlmacenHuellas huellas = chkCifrada.isSelected() ? HUELLAS : null;
        Thread conector = new Thread(() -> {
            try {
                Conexion conexion = Conexion.abrir(servidor, puerto, huellas);
                SwingUtilities.invokeLater(() -> conectado(conexion, servidor, puerto, nombre, contrasena));
            } catch (HuellaCambiadaException e) {
                SwingUtilities.invokeLater(() -> huellaCambiada(e));
            } catch (SSLException e) {
                SwingUtilities.invokeLater(() -> {
                    setConectando(false);
                    mostrarError(e.getMessage() + " Desmarca «Conexión cifrada» o activa el TLS en el servidor.");
                });
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    setConectando(false);
                    mostrarError("No se puede conectar con " + servidor + ":" + puerto
                            + ". ¿Está el servidor encendido?");
                });
            }
        }, "Conectando con el servidor");
        conector.setDaemon(true);
        conector.start();
    }

    /**
     * El certificado del servidor no es el de otras veces: se explica y el usuario decide si
     * se fía del nuevo (por ejemplo, porque se ha reinstalado el servidor).
     */
    private void huellaCambiada(HuellaCambiadaException e) {
        setConectando(false);
        boolean fiarse = Dialogo.confirmar(this, "El certificado del servidor ha cambiado",
                "El servidor " + e.getServidor() + " presenta un certificado distinto al de otras veces.\n\n"
                        + "Antes:\n" + enDosLineas(e.getAnterior()) + "\nAhora:\n" + enDosLineas(e.getNueva()) + "\n\n"
                        + "Si no se ha reinstalado el servidor, alguien podría estar interceptando la conexión. "
                        + "Compara la huella con la que enseña la ventana del servidor.",
                "Confiar en el nuevo", "Cancelar");
        if (fiarse) {
            HUELLAS.guardar(e.getServidor(), e.getNueva());
            entrar();
        } else {
            mostrarError("No se ha entrado: el certificado del servidor ha cambiado.");
        }
    }

    /** Parte una huella (95 caracteres sin espacios) en dos líneas, para que quepa en el aviso. */
    private static String enDosLineas(String huella) {
        int mitad = huella.length() / 2;
        int corte = huella.indexOf(':', mitad);
        return corte < 0 ? huella : huella.substring(0, corte + 1) + "\n" + huella.substring(corte + 1);
    }

    /** Ya hay conexión: crea el cliente (que empieza a leer) y envía LOGIN. */
    private void conectado(Conexion conexion, String servidor, int puerto, String nombre, String contrasena) {
        cliente = new ClienteGo(conexion, nombre, contrasena, servidor, puerto, this);
        cliente.enviar(new Mensaje(Comando.LOGIN, nombre, contrasena));
    }

    /** Respuesta del servidor al LOGIN: si es correcto, abre la sala; si no, muestra el motivo. */
    @Override
    public void recibir(Mensaje mensaje) {
        if (mensaje.getComando() == Comando.LOGIN_OK) {
            Preferencias.get().setServidor(cliente.getServidor());   // la próxima vez, ya rellenos
            Preferencias.get().setPuerto(cliente.getPuerto());
            Preferencias.get().setNombre(cliente.getNombre());
            Preferencias.get().setCifrada(chkCifrada.isSelected());
            SalaFrame sala = new SalaFrame(cliente);
            cliente.setPantalla(sala);   // los mensajes siguientes (PLAYERS, GAMES...) ya van a la sala
            sala.setVisible(true);
            dispose();
        } else if (mensaje.getComando() == Comando.LOGIN_ERROR || mensaje.getComando() == Comando.ERROR) {
            // ERROR antes de entrar: el servidor no nos admite (por ejemplo, habla otra versión del protocolo)
            cliente.cerrar();
            cliente = null;
            setConectando(false);
            mostrarError(mensaje.getResto(0));
        }
    }

    @Override
    public void conexionPerdida() {
        cliente = null;
        setConectando(false);
        mostrarError("Se ha perdido la conexión con el servidor.");
    }

    /** Mientras se conecta, el botón no se puede pulsar y dice "Conectando...". */
    private void setConectando(boolean conectando) {
        btnEntrar.setEnabled(!conectando);
        btnEntrar.setText(conectando ? "Conectando..." : "Entrar");
        btnEntrar.setBackground(conectando ? Tema.BOTON_APAGADO : Tema.BOTON_VERDE);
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
        if (!Protocol.esNombreValido(getNombre())) {
            return "El nombre puede tener hasta " + Protocol.LONGITUD_MAXIMA_NOMBRE
                    + " letras, números o '_' (sin espacios).";
        }
        if (new String(getContrasena()).contains(Protocol.SEPARADOR)) {
            return "La contraseña no puede contener el carácter " + Protocol.SEPARADOR;
        }
        if (getContrasena().length == 0) {
            return "Escribe tu contraseña.";
        }
        return "";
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
