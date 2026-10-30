package es.uclm.go.server.gui;

import es.uclm.go.common.gui.RankingDialog;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ItemEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana del servidor: estado, jugadores conectados, partidas en curso, registro de actividad
 * y datos de los jugadores registrados en la BBDD (ficha, eliminar y ranking).
 * En la Práctica 3 muestra datos de ejemplo.
 */
public final class ServidorFrame extends JFrame {

    // Constantes
    private static final int PUERTO_POR_DEFECTO = 5000;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    // Atributos
    private final int puerto;
    private final Map<String, int[]> fichasDeEjemplo = new HashMap<>();   // solo Pr.3

    private final JLabel lblEstadoServidor = Tema.texto("", Tema.NORMAL);
    private final JLabel lblEstadoBBDD = Tema.texto("", Tema.NORMAL);
    private final JButton btnDetener = Tema.boton("Detener servidor", Tema.BOTON_ROJO);

    private final JLabel lblConectados = Tema.encabezado("Conectados");
    private final DefaultListModel<String> modeloConectados = new DefaultListModel<>();

    private final DefaultTableModel modeloPartidas = new DefaultTableModel(
            new Object[] {"Nº", "Negras", "Blancas", "Tablero", "Jugada", "Turno"}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;
        }
    };
    private final JTable tablaPartidas = new JTable(modeloPartidas);
    private final JTextArea areaRegistro = new JTextArea();

    private final JComboBox<String> cmbJugadores = Tema.combo(new JComboBox<>());
    private final JLabel lblRegistrado = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblUltimoAcceso = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblPartidas = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblGanadas = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblPerdidas = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblEmpatadas = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblPorcentaje = Tema.texto("-", Tema.NORMAL);
    private final JLabel lblElo = Tema.texto("-", Tema.NORMAL);
    private final JButton btnRanking = Tema.boton("Ver ranking", Tema.BOTON);
    private final JButton btnEliminar = Tema.boton("Eliminar jugador", Tema.BOTON_ROJO);

    // Constructores
    public ServidorFrame(int puerto) {
        super("Servidor de Go");
        this.puerto = puerto;

        JPanel raiz = new JPanel(new BorderLayout(14, 14));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(16, 16, 16, 16));
        raiz.add(crearCabecera(), BorderLayout.NORTH);
        raiz.add(crearConectados(), BorderLayout.WEST);
        raiz.add(crearCentro(), BorderLayout.CENTER);
        raiz.add(crearFicha(), BorderLayout.EAST);
        setContentPane(raiz);

        cmbJugadores.addItemListener(e -> {
            if (e.getStateChange() == ItemEvent.SELECTED) {
                jugadorSeleccionado();
            }
        });
        btnEliminar.addActionListener(e -> eliminarJugador());
        btnRanking.addActionListener(e -> verRanking());
        btnDetener.addActionListener(e -> detener());

        cargarDatosDeEjemplo();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1120, 660);
        setMinimumSize(new Dimension(950, 560));
        setLocationRelativeTo(null);
    }

    // Metodos
    /** Punto de entrada del servidor: abre su ventana en el hilo de Swing. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServidorFrame(PUERTO_POR_DEFECTO).setVisible(true));
    }

    /** Indicadores de la cabecera: verde si funciona, rojo si no. */
    public void setEstado(boolean escuchando, boolean bbddConectada) {
        lblEstadoServidor.setText("   ●  " + (escuchando ? "Escuchando en el puerto " + puerto : "Servidor detenido"));
        lblEstadoServidor.setForeground(escuchando ? Tema.OK : Tema.ERROR);
        lblEstadoBBDD.setText("     ●  " + (bbddConectada ? "BBDD conectada" : "BBDD sin conexión"));
        lblEstadoBBDD.setForeground(bbddConectada ? Tema.OK : Tema.ERROR);
    }

    /** Sustituye la lista de jugadores conectados. */
    public void setConectados(List<String> jugadores) {
        modeloConectados.clear();
        modeloConectados.addAll(jugadores);
        lblConectados.setText("CONECTADOS (" + jugadores.size() + ")");
    }

    /** Vacía la tabla de partidas. */
    public void limpiarPartidas() {
        modeloPartidas.setRowCount(0);
    }

    /** Añade una partida a la tabla (jugada 0 = aún no ha empezado). */
    public void anadirPartida(int id, String negras, String blancas, int tamano, int jugada, String turno) {
        modeloPartidas.addRow(new Object[] {id, negras, blancas, tamano + "x" + tamano,
                jugada == 0 ? "—" : String.valueOf(jugada), turno});
    }

    /** Añade una línea al registro de actividad: "hh:mm:ss  texto". */
    public void registrar(String texto) {
        if (areaRegistro.getDocument().getLength() > 0) {
            areaRegistro.append("\n");
        }
        areaRegistro.append(LocalTime.now().format(HORA) + "  " + texto);
        areaRegistro.setCaretPosition(areaRegistro.getDocument().getLength());
    }

    /** Sustituye la lista de jugadores registrados del combobox. */
    public void setJugadoresRegistrados(List<String> nombres) {
        cmbJugadores.removeAllItems();
        for (String n : nombres) {
            cmbJugadores.addItem(n);
        }
        actualizarFichaVacia();
    }

    /** Muestra los datos del jugador elegido; el % de victorias se calcula aquí. */
    public void mostrarFicha(String registrado, String ultimoAcceso, int partidas, int ganadas,
                             int perdidas, int empatadas, int elo) {
        lblRegistrado.setText(registrado);
        lblUltimoAcceso.setText(ultimoAcceso);
        lblPartidas.setText(String.valueOf(partidas));
        lblGanadas.setText(String.valueOf(ganadas));
        lblPerdidas.setText(String.valueOf(perdidas));
        lblEmpatadas.setText(String.valueOf(empatadas));
        lblPorcentaje.setText(partidas == 0 ? "-" : Math.round(100.0 * ganadas / partidas) + " %");
        lblElo.setText(String.valueOf(elo));
    }

    /** Cabecera: título, indicadores de estado y botón Detener. */
    private JPanel crearCabecera() {
        JPanel izquierda = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        izquierda.setOpaque(false);
        izquierda.add(Tema.texto("Servidor de Go", Tema.TITULO));
        izquierda.add(lblEstadoServidor);
        izquierda.add(lblEstadoBBDD);

        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        derecha.setOpaque(false);
        derecha.add(btnDetener);

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        cabecera.add(izquierda, BorderLayout.WEST);
        cabecera.add(derecha, BorderLayout.EAST);
        return cabecera;
    }

    /** Columna izquierda: lista de conectados. */
    private JPanel crearConectados() {
        JPanel conectados = tarjeta(lblConectados, Tema.lista(new JList<>(modeloConectados)));
        conectados.setPreferredSize(new Dimension(220, 0));
        return conectados;
    }

    /** Centro: tabla de partidas (arriba) y registro de actividad (abajo). */
    private JPanel crearCentro() {
        int[] anchos = {40, 90, 90, 65, 60, 130};
        for (int i = 0; i < anchos.length; i++) {
            tablaPartidas.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tablaPartidas.getColumnModel().getColumn(0).setMaxWidth(anchos[0]);

        areaRegistro.setEditable(false);
        areaRegistro.setBackground(Tema.CAMPO);
        areaRegistro.setForeground(Tema.TEXTO_SUAVE);
        areaRegistro.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));   // letra de ancho fijo: columnas alineadas
        areaRegistro.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane desplazamiento = new JScrollPane(areaRegistro);
        desplazamiento.setBorder(BorderFactory.createLineBorder(Tema.BORDE));
        JPanel registro = tarjeta(Tema.encabezado("Registro de actividad"), desplazamiento);
        registro.setPreferredSize(new Dimension(0, 190));

        JPanel centro = new JPanel(new BorderLayout(0, 14));
        centro.setOpaque(false);
        centro.add(tarjeta(Tema.encabezado("Partidas"), Tema.tabla(tablaPartidas)), BorderLayout.CENTER);
        centro.add(registro, BorderLayout.SOUTH);
        return centro;
    }

    /** Columna derecha: combobox de jugadores registrados, su ficha y los botones. */
    private Tarjeta crearFicha() {
        Tarjeta ficha = new Tarjeta();
        ficha.setPreferredSize(new Dimension(270, 0));
        ficha.add(aIzquierda(Tema.encabezado("Jugadores registrados")));
        ficha.add(Box.createVerticalStrut(8));
        ficha.add(aIzquierda(cmbJugadores));
        ficha.add(Box.createVerticalStrut(14));
        ficha.add(filaDato("Registrado", lblRegistrado));
        ficha.add(filaDato("Último acceso", lblUltimoAcceso));
        ficha.add(filaDato("Partidas", lblPartidas));
        ficha.add(filaDato("Ganadas", lblGanadas));
        ficha.add(filaDato("Perdidas", lblPerdidas));
        ficha.add(filaDato("Empatadas", lblEmpatadas));
        ficha.add(filaDato("% victorias", lblPorcentaje));
        ficha.add(filaDato("Elo", lblElo));
        ficha.add(Box.createVerticalGlue());
        ficha.add(aIzquierda(btnRanking));
        ficha.add(Box.createVerticalStrut(8));
        ficha.add(aIzquierda(btnEliminar));
        return ficha;
    }

    /** Tarjeta con un encabezado arriba y el contenido ocupando el resto. */
    private static JPanel tarjeta(JLabel encabezado, JComponent contenido) {
        Tarjeta t = new Tarjeta();
        t.setLayout(new BorderLayout(0, 8));
        t.add(encabezado, BorderLayout.NORTH);
        t.add(contenido, BorderLayout.CENTER);
        return t;
    }

    /** Fila "Ganadas .......... 7" de la ficha. */
    private static JPanel filaDato(String texto, JLabel valor) {
        JLabel etiqueta = Tema.texto(texto, Tema.NORMAL);
        etiqueta.setForeground(Tema.TEXTO_SUAVE);
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.setBorder(new EmptyBorder(3, 0, 3, 0));
        fila.add(etiqueta, BorderLayout.WEST);
        fila.add(valor, BorderLayout.EAST);
        return (JPanel) aIzquierda(fila);
    }

    /** Alinea un componente a la izquierda y le deja ocupar todo el ancho disponible. */
    private static JComponent aIzquierda(JComponent c) {
        c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    /** Muestra la ficha del jugador elegido en el combobox. En la Pr.3, desde los datos de ejemplo. */
    private void jugadorSeleccionado() {
        String nombre = (String) cmbJugadores.getSelectedItem();
        int[] d = fichasDeEjemplo.get(nombre);
        if (d != null) {
            mostrarFicha("28/10/2026", "30/10/2026 10:06", d[0], d[1], d[2], d[3], d[4]);
        }
    }

    /** Pide confirmación y quita el jugador elegido. En la Pr.5 lo borrará de la BBDD. */
    private void eliminarJugador() {
        String nombre = (String) cmbJugadores.getSelectedItem();
        if (nombre == null) {
            return;   // el combobox está vacío
        }
        int respuesta = JOptionPane.showConfirmDialog(this,
                "¿Eliminar a " + nombre + "? Sus partidas se conservan en el historial.",
                "Eliminar jugador", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (respuesta != JOptionPane.YES_OPTION) {
            return;
        }
        cmbJugadores.removeItem(nombre);
        fichasDeEjemplo.remove(nombre);
        registrar("Jugador eliminado: " + nombre);
        actualizarFichaVacia();
    }

    /** Si ya no queda nadie en el combobox, vacía la ficha y desactiva Eliminar. */
    private void actualizarFichaVacia() {
        boolean vacio = cmbJugadores.getItemCount() == 0;
        btnEliminar.setEnabled(!vacio);
        btnEliminar.setBackground(vacio ? Tema.BOTON_APAGADO : Tema.BOTON_ROJO);
        if (vacio) {
            for (JLabel l : new JLabel[] {lblRegistrado, lblUltimoAcceso, lblPartidas, lblGanadas,
                    lblPerdidas, lblEmpatadas, lblPorcentaje, lblElo}) {
                l.setText("-");
            }
        }
    }

    /** Abre el ranking. En la Pr.3, con datos de ejemplo. */
    private void verRanking() {
        RankingDialog ranking = new RankingDialog(this);
        ranking.cargarDatosDeEjemplo();
        ranking.setVisible(true);
    }

    /** Pide confirmación y cierra el servidor. En la Pr.4 cerrará antes el socket y avisará a los clientes. */
    private void detener() {
        int respuesta = JOptionPane.showConfirmDialog(this,
                "¿Detener el servidor? Se desconectará a todos los jugadores.",
                "Detener servidor", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (respuesta == JOptionPane.YES_OPTION) {
            dispose();
            System.exit(0);
        }
    }

    /** Datos inventados para la maqueta de la Práctica 3. En la Práctica 4 este método se borra. */
    private void cargarDatosDeEjemplo() {
        setEstado(true, true);
        setConectados(List.of("pablo  · en sala", "lucia  · en sala", "marcos  · partida 1",
                "bot_mcts  · partida 1", "ana  · mirando 1"));
        anadirPartida(1, "marcos", "bot_mcts", 9, 34, "Blancas");
        anadirPartida(2, "lucia", "—", 13, 0, "Esperando rival");
        anadirPartida(3, "ana", "—", 9, 0, "Esperando rival");

        // partidas, ganadas, perdidas, empatadas, elo
        fichasDeEjemplo.put("pablo", new int[] {12, 7, 5, 0, 1264});
        fichasDeEjemplo.put("ana", new int[] {3, 1, 2, 0, 1190});
        fichasDeEjemplo.put("bot_mcts", new int[] {18, 9, 9, 0, 1231});
        fichasDeEjemplo.put("lucia", new int[] {9, 3, 6, 0, 1158});
        fichasDeEjemplo.put("marcos", new int[] {20, 15, 5, 0, 1342});
        setJugadoresRegistrados(List.of("pablo", "ana", "bot_mcts", "lucia", "marcos"));
        jugadorSeleccionado();

        registrar("Servidor iniciado en el puerto " + puerto);
        registrar("Conectado a la base de datos go_db");
        registrar("marcos ha entrado (desde 192.168.1.23)");
        registrar("Partida 1 creada: marcos vs bot_mcts (9x9)");
        registrar("pablo ha entrado (desde 192.168.1.40)");
        registrar("lucia: contraseña incorrecta");
        registrar("lucia ha entrado (desde 192.168.1.41)");
    }
}