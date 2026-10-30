package es.uclm.go.client.gui;

import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.RankingDialog;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.Piedra;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

/**
 * Sala del cliente: estadísticas propias, jugadores conectados, partidas abiertas, chat
 * y creación de partidas. En la Práctica 3 muestra datos de ejemplo; en la 4 los recibirá del servidor.
 */
public final class SalaFrame extends JFrame {

    // Constantes
    private static final int[] TAMANOS = {9, 13, 19};
    private static final double KOMI_POR_DEFECTO = 7.5;
    private static final double KOMI_MAXIMO = 50;
    private static final int ANCHO_COLUMNA = 240;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    // Atributos
    private final String nombre;

    private final JLabel lblPartidas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblGanadas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblPerdidas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblEmpatadas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblPorcentaje = Tema.texto("-", Tema.NORMAL);

    private final JLabel lblConectados = Tema.encabezado("Conectados");
    private final DefaultListModel<String> modeloConectados = new DefaultListModel<>();

    private final DefaultTableModel modeloPartidas = new DefaultTableModel(
            new Object[] {"Nº", "Negras", "Blancas", "Tablero", "Estado"}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;   // la tabla solo se mira, no se edita
        }
    };
    private final JTable tablaPartidas = new JTable(modeloPartidas);

    private final JTextArea areaChat = new JTextArea();
    private final JTextField txtChat = Tema.campo(new JTextField());

    private final JComboBox<String> cmbTablero = Tema.combo(new JComboBox<>(new String[] {"9 x 9", "13 x 13", "19 x 19"}));
    private final JComboBox<String> cmbColor = Tema.combo(new JComboBox<>(new String[] {"Al azar", "Negras", "Blancas"}));
    private final JTextField txtKomi = Tema.campo(new JTextField(String.valueOf(KOMI_POR_DEFECTO)));
    private final JCheckBox chkAutomatico = new JCheckBox("<html>Jugar en modo automático<br>(la IA mueve por mí)</html>");
    private final JLabel lblErrorNueva = Tema.texto(" ", Tema.NORMAL.deriveFont(12f));

    private final JButton btnRanking = Tema.boton("Ranking", Tema.BOTON);
    private final JButton btnSalir = Tema.boton("Salir", Tema.BOTON_ROJO);
    private final JButton btnActualizar = Tema.boton("Actualizar", Tema.BOTON);
    private final JButton btnMirar = Tema.boton("Mirar partida", Tema.BOTON);
    private final JButton btnUnirse = Tema.boton("Unirse", Tema.BOTON_VERDE);
    private final JButton btnEnviar = Tema.boton("Enviar", Tema.BOTON);
    private final JButton btnCrear = Tema.boton("Crear partida", Tema.BOTON_VERDE);

    // Constructores
    public SalaFrame(String nombre, String servidor, int puerto) {
        super("Go en red - Sala");
        this.nombre = nombre;

        JPanel raiz = new JPanel(new BorderLayout(14, 14));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(16, 16, 16, 16));
        raiz.add(crearCabecera(servidor, puerto), BorderLayout.NORTH);
        raiz.add(crearColumnaIzquierda(), BorderLayout.WEST);
        raiz.add(crearCentro(), BorderLayout.CENTER);
        raiz.add(crearNuevaPartida(), BorderLayout.EAST);
        setContentPane(raiz);

        btnEnviar.addActionListener(e -> enviarChat());
        txtChat.addActionListener(e -> enviarChat());   // Intro en el campo también envía
        btnCrear.addActionListener(e -> crearPartida());
        btnUnirse.addActionListener(e -> anadirAviso("Unirse a partidas estará disponible en la Práctica 4."));
        btnMirar.addActionListener(e -> anadirAviso("Mirar partidas estará disponible en la Práctica 4."));
        btnActualizar.addActionListener(e -> anadirAviso("Las estadísticas se pedirán al servidor en la Práctica 4."));
        btnRanking.addActionListener(e -> verRanking());
        btnSalir.addActionListener(e -> salir());

        // Unirse y Mirar solo tienen sentido con una partida seleccionada
        tablaPartidas.getSelectionModel().addListSelectionListener(e -> actualizarBotonesPartida());
        actualizarBotonesPartida();

        cargarDatosDeEjemplo();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1060, 700);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);
    }

    // Metodos
    /** Muestra las estadísticas del jugador; el porcentaje de victorias se calcula aquí. */
    public void setEstadisticas(int partidas, int ganadas, int perdidas, int empatadas) {
        lblPartidas.setText(String.valueOf(partidas));
        lblGanadas.setText(String.valueOf(ganadas));
        lblPerdidas.setText(String.valueOf(perdidas));
        lblEmpatadas.setText(String.valueOf(empatadas));
        lblPorcentaje.setText(partidas == 0 ? "-" : Math.round(100.0 * ganadas / partidas) + " %");
    }

    /** Sustituye la lista de jugadores conectados. */
    public void setConectados(List<String> jugadores) {
        modeloConectados.clear();
        modeloConectados.addAll(jugadores);
        lblConectados.setText("CONECTADOS (" + jugadores.size() + ")");
    }

    /** Vacía la tabla de partidas (antes de recibir la lista nueva). */
    public void limpiarPartidas() {
        modeloPartidas.setRowCount(0);
    }

    /** Añade una fila a la tabla de partidas. */
    public void anadirPartida(int id, String negras, String blancas, int tamano, String estado) {
        modeloPartidas.addRow(new Object[] {id, negras, blancas, tamano + "x" + tamano, estado});
    }

    /** Añade un mensaje de un jugador al chat: "[hh:mm] autor: texto". */
    public void anadirMensaje(String autor, String texto) {
        anadirLinea(autor + ": " + texto);
    }

    /** Añade un aviso al chat (entradas, salidas, mensajes del sistema): "[hh:mm] · texto". */
    public void anadirAviso(String texto) {
        anadirLinea("· " + texto);
    }

    /** Barra superior: saludo, estado de la conexión y botones Ranking y Salir. */
    private JPanel crearCabecera(String servidor, int puerto) {
        JLabel hola = Tema.texto("Hola, " + nombre, Tema.TITULO);
        hola.setIcon(new IconoPiedra(Piedra.NEGRA, 24));
        hola.setIconTextGap(10);
        JLabel conexion = Tema.texto("   ●  Conectado a " + servidor + ":" + puerto, Tema.NORMAL);
        conexion.setForeground(Tema.OK);

        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        izquierda.setOpaque(false);
        izquierda.add(hola);
        izquierda.add(conexion);

        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        derecha.setOpaque(false);
        derecha.add(btnRanking);
        derecha.add(btnSalir);

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        cabecera.add(izquierda, BorderLayout.WEST);
        cabecera.add(derecha, BorderLayout.EAST);
        return cabecera;
    }

    /** Columna izquierda: tarjeta de estadísticas y lista de conectados. */
    private JPanel crearColumnaIzquierda() {
        Tarjeta estadisticas = new Tarjeta();
        estadisticas.add(aIzquierda(Tema.encabezado("Mis estadísticas")));
        estadisticas.add(Box.createVerticalStrut(8));
        estadisticas.add(filaDato("Partidas", lblPartidas));
        estadisticas.add(filaDato("Ganadas", lblGanadas));
        estadisticas.add(filaDato("Perdidas", lblPerdidas));
        estadisticas.add(filaDato("Empatadas", lblEmpatadas));
        estadisticas.add(filaDato("% victorias", lblPorcentaje));
        estadisticas.add(Box.createVerticalStrut(10));
        estadisticas.add(aIzquierda(btnActualizar));

        JPanel columna = new JPanel(new BorderLayout(0, 14));
        columna.setOpaque(false);
        columna.setPreferredSize(new Dimension(ANCHO_COLUMNA - 10, 0));
        columna.add(estadisticas, BorderLayout.NORTH);
        columna.add(tarjeta(lblConectados, Tema.lista(new JList<>(modeloConectados))), BorderLayout.CENTER);
        return columna;
    }

    /** Centro: tarjeta de partidas abiertas (arriba) y chat de la sala (abajo). */
    private JPanel crearCentro() {
        tablaPartidas.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        int[] anchos = {40, 90, 90, 70, 170};
        for (int i = 0; i < anchos.length; i++) {
            tablaPartidas.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tablaPartidas.getColumnModel().getColumn(0).setMaxWidth(anchos[0]);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acciones.setOpaque(false);
        acciones.add(btnMirar);
        acciones.add(btnUnirse);
        JPanel partidas = new JPanel(new BorderLayout(0, 10));
        partidas.setOpaque(false);
        partidas.add(Tema.tabla(tablaPartidas), BorderLayout.CENTER);
        partidas.add(acciones, BorderLayout.SOUTH);

        areaChat.setEditable(false);
        areaChat.setLineWrap(true);
        areaChat.setWrapStyleWord(true);   // parte las líneas largas por palabras completas
        areaChat.setBackground(Tema.CAMPO);
        areaChat.setForeground(Tema.TEXTO);
        areaChat.setFont(Tema.NORMAL.deriveFont(13f));
        areaChat.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane desplazamientoChat = new JScrollPane(areaChat);
        desplazamientoChat.setBorder(BorderFactory.createLineBorder(Tema.BORDE));
        JPanel envio = new JPanel(new BorderLayout(8, 0));
        envio.setOpaque(false);
        envio.add(txtChat, BorderLayout.CENTER);
        envio.add(btnEnviar, BorderLayout.EAST);
        JPanel chat = new JPanel(new BorderLayout(0, 8));
        chat.setOpaque(false);
        chat.add(desplazamientoChat, BorderLayout.CENTER);
        chat.add(envio, BorderLayout.SOUTH);
        JPanel tarjetaChat = tarjeta(Tema.encabezado("Chat de la sala"), chat);
        tarjetaChat.setPreferredSize(new Dimension(0, 220));

        JPanel centro = new JPanel(new BorderLayout(0, 14));
        centro.setOpaque(false);
        centro.add(tarjeta(Tema.encabezado("Partidas abiertas"), partidas), BorderLayout.CENTER);
        centro.add(tarjetaChat, BorderLayout.SOUTH);
        return centro;
    }

    /** Columna derecha: opciones de la partida nueva y botón Crear. */
    private Tarjeta crearNuevaPartida() {
        chkAutomatico.setOpaque(false);
        chkAutomatico.setForeground(Tema.TEXTO);
        chkAutomatico.setFont(Tema.NORMAL.deriveFont(13f));
        chkAutomatico.setFocusPainted(false);
        lblErrorNueva.setForeground(Tema.ERROR);

        Tarjeta nueva = new Tarjeta();
        nueva.setPreferredSize(new Dimension(ANCHO_COLUMNA, 0));
        nueva.add(aIzquierda(Tema.encabezado("Nueva partida")));
        nueva.add(Box.createVerticalStrut(12));
        nueva.add(aIzquierda(etiquetaSuave("Tablero")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(cmbTablero));
        nueva.add(Box.createVerticalStrut(10));
        nueva.add(aIzquierda(etiquetaSuave("Mi color")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(cmbColor));
        nueva.add(Box.createVerticalStrut(10));
        nueva.add(aIzquierda(etiquetaSuave("Komi")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(txtKomi));
        nueva.add(Box.createVerticalStrut(14));
        nueva.add(aIzquierda(chkAutomatico));
        nueva.add(Box.createVerticalStrut(8));
        nueva.add(aIzquierda(lblErrorNueva));
        nueva.add(Box.createVerticalGlue());
        nueva.add(aIzquierda(btnCrear));
        return nueva;
    }

    /** Tarjeta con un encabezado arriba y el contenido ocupando el resto. */
    private static JPanel tarjeta(JLabel encabezado, JComponent contenido) {
        Tarjeta t = new Tarjeta();
        t.setLayout(new BorderLayout(0, 8));
        t.add(encabezado, BorderLayout.NORTH);
        t.add(contenido, BorderLayout.CENTER);
        return t;
    }

    /** Fila "Ganadas .......... 7" de la tarjeta de estadísticas. */
    private static JPanel filaDato(String texto, JLabel valor) {
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.setBorder(new EmptyBorder(2, 0, 2, 0));
        fila.add(etiquetaSuave(texto), BorderLayout.WEST);
        fila.add(valor, BorderLayout.EAST);
        return (JPanel) aIzquierda(fila);
    }

    private static JLabel etiquetaSuave(String texto) {
        JLabel l = Tema.texto(texto, Tema.NORMAL);
        l.setForeground(Tema.TEXTO_SUAVE);
        return l;
    }

    /** Alinea un componente a la izquierda y le deja ocupar todo el ancho disponible. */
    private static JComponent aIzquierda(JComponent c) {
        c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    private void anadirLinea(String linea) {
        if (areaChat.getDocument().getLength() > 0) {
            areaChat.append("\n");
        }
        areaChat.append("[" + LocalTime.now().format(HORA) + "] " + linea);
        areaChat.setCaretPosition(areaChat.getDocument().getLength());   // baja hasta el último mensaje
    }

    /** Envía lo escrito en el chat. En la Pr.3 solo lo muestra; en la Pr.4 se mandará al servidor. */
    private void enviarChat() {
        String texto = txtChat.getText().trim();
        if (texto.isEmpty()) {
            return;
        }
        anadirMensaje(nombre, texto);
        txtChat.setText("");
    }

    /** Comprueba el komi y abre la partida. En la Pr.3, una partida local con el tablero y komi elegidos. */
    private void crearPartida() {
        double komi;
        try {
            komi = Double.parseDouble(txtKomi.getText().trim().replace(',', '.'));   // acepta 7,5 y 7.5
        } catch (NumberFormatException e) {
            lblErrorNueva.setText("El komi debe ser un número.");
            return;
        }
        if (komi < 0 || komi > KOMI_MAXIMO) {
            lblErrorNueva.setText("El komi debe estar entre 0 y " + (int) KOMI_MAXIMO + ".");
            return;
        }
        lblErrorNueva.setText(" ");
        int tamano = TAMANOS[cmbTablero.getSelectedIndex()];
        new PartidaLocalFrame(tamano, komi).setVisible(true);
    }

    /** Activa Unirse y Mirar solo si hay una partida seleccionada. */
    private void actualizarBotonesPartida() {
        boolean haySeleccion = tablaPartidas.getSelectedRow() >= 0;
        btnUnirse.setEnabled(haySeleccion);
        btnMirar.setEnabled(haySeleccion);
        btnUnirse.setBackground(haySeleccion ? Tema.BOTON_VERDE : Tema.BOTON_APAGADO);
        btnMirar.setBackground(haySeleccion ? Tema.BOTON : Tema.BOTON_APAGADO);
    }

    /** Abre el ranking. En la Pr.3, con datos de ejemplo; en la Pr.4 se pedirá al servidor. */
    private void verRanking() {
        RankingDialog ranking = new RankingDialog(this);
        ranking.cargarDatosDeEjemplo();
        ranking.setVisible(true);
    }

    /** Cierra la sala y vuelve a la ventana de login. */
    private void salir() {
        dispose();
        new LoginFrame().setVisible(true);
    }

    /** Datos inventados para la maqueta de la Práctica 3. En la Práctica 4 este método se borra. */
    private void cargarDatosDeEjemplo() {
        setEstadisticas(12, 7, 5, 0);
        setConectados(List.of(nombre + "  (tú)", "lucia  · en sala", "marcos  · jugando",
                "bot_mcts  · en sala", "ana  · mirando"));
        anadirPartida(1, "marcos", "bot_mcts", 9, "En juego · jugada 34");
        anadirPartida(2, "lucia", "—", 13, "Esperando rival");
        anadirPartida(3, "ana", "—", 9, "Esperando rival");
        anadirMensaje("lucia", "¿alguien para una de 13x13?");
        anadirMensaje("marcos", "luego, ahora estoy jugando contra el bot");
        anadirAviso(nombre + " ha entrado en la sala");
    }
}