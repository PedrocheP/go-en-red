package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.gui.IconoPrograma;
import es.uclm.go.common.gui.Dialogo;
import es.uclm.go.common.gui.HistorialDialog;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.gui.RankingDialog;
import es.uclm.go.common.gui.RepeticionDialog;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.common.protocol.Repeticion;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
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
 * y creación de partidas. Los botones envían mensajes al servidor y lo que este responde
 * llega por recibir(), siempre en el hilo de Swing.
 */
public final class SalaFrame extends JFrame implements PantallaCliente {

    // Constantes
    private static final int[] TAMANOS = {9, 13, 19};
    /** Lo que se envía en CREATE según la opción de "Mi color": Al azar, Negras, Blancas. */
    private static final String[] COLORES = {Protocol.COLOR_AZAR, Piedra.NEGRA.name(), Piedra.BLANCA.name()};
    /** Los tiempos que se pueden elegir al crear una partida. */
    private static final ControlTiempo[] TIEMPOS = {
            ControlTiempo.SIN_LIMITE,
            new ControlTiempo(60, 10, 3),      // relámpago
            new ControlTiempo(300, 20, 3),
            new ControlTiempo(600, 30, 3),
            new ControlTiempo(1800, 30, 5),
    };
    /** Las piedras de ventaja que se pueden elegir: ninguna o de 2 a 9. */
    private static final String[] VENTAJAS = {"Sin ventaja", "2 piedras", "3 piedras", "4 piedras", "5 piedras",
            "6 piedras", "7 piedras", "8 piedras", "9 piedras"};
    /** Con hándicap el komi habitual es medio punto: solo sirve para que no haya empates. */
    private static final double KOMI_CON_VENTAJA = 0.5;
    private static final double KOMI_POR_DEFECTO = 7.5;
    private static final double KOMI_MAXIMO = 50;
    private static final int ANCHO_COLUMNA = 240;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    // Atributos
    private final ClienteGo cliente;
    private final String nombre;

    private final JLabel lblPartidas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblGanadas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblPerdidas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblEmpatadas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblPorcentaje = Tema.texto("-", Tema.NORMAL);

    private final JLabel lblConectados = Tema.encabezado("Conectados");
    private final DefaultListModel<String> modeloConectados = new DefaultListModel<>();
    private final JList<String> listaConectados = new JList<>(modeloConectados);
    /** Los nombres de los conectados, en el mismo orden que las líneas de la lista. */
    private final List<String> nombresConectados = new ArrayList<>();

    private final DefaultTableModel modeloPartidas = new DefaultTableModel(
            new Object[] {"Nº", "Negras", "Blancas", "Tablero", "Tiempo", "Estado"}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;   // la tabla solo se mira, no se edita
        }
    };
    private final JTable tablaPartidas = new JTable(modeloPartidas);

    private final JTextArea areaChat = new JTextArea();
    private final JTextField txtChat = Tema.campo(new JTextField());

    private final JComboBox<String> cmbTablero =
            Tema.combo(new JComboBox<>(new String[] {"9 x 9", "13 x 13", "19 x 19"}));
    private final JComboBox<String> cmbColor =
            Tema.combo(new JComboBox<>(new String[] {"Al azar", "Negras", "Blancas"}));
    private final JComboBox<ControlTiempo> cmbTiempo = Tema.combo(new JComboBox<>(TIEMPOS));
    private final JComboBox<String> cmbVentaja = Tema.combo(new JComboBox<>(VENTAJAS));
    private final JTextField txtKomi = Tema.campo(new JTextField(String.valueOf(KOMI_POR_DEFECTO)));
    private final JCheckBox chkAutomatico = Tema.casilla(
            new JCheckBox("<html>Jugar en modo automático<br>(la IA mueve por mí)</html>"));
    private final JComboBox<NivelIA> cmbNivel = Tema.combo(new JComboBox<>(NivelIA.values()));
    private final JLabel lblErrorNueva = Tema.texto(" ", Tema.NORMAL.deriveFont(12f));

    private final JButton btnMisPartidas = Tema.boton("Mis partidas", Tema.BOTON);
    private final JButton btnRanking = Tema.boton("Ranking", Tema.BOTON);
    private final JButton btnAbrirSgf = Tema.boton("Abrir SGF", Tema.BOTON);
    private final JButton btnSalir = Tema.boton("Salir", Tema.BOTON_ROJO);
    private final javax.swing.JCheckBox chkSonido = Tema.casilla(new javax.swing.JCheckBox("Sonido"));
    private final JButton btnActualizar = Tema.boton("Actualizar", Tema.BOTON);
    private final JButton btnMirar = Tema.boton("Mirar partida", Tema.BOTON);
    private final JButton btnUnirse = Tema.boton("Unirse", Tema.BOTON_VERDE);
    private final JButton btnEnviar = Tema.boton("Enviar", Tema.BOTON);
    private final JButton btnCrear = Tema.boton("Crear partida", Tema.BOTON_VERDE);
    private final JButton btnRapida = Tema.boton("Partida rápida", Tema.BOTON);
    private final JButton btnRetar = Tema.boton("Retar", Tema.BOTON);
    private boolean buscandoRival;   // hemos pedido partida rápida y aún no hay rival

    private HistorialDialog historialAbierto;      // null si no hay ninguno abierto
    private RepeticionDialog repeticionAbierta;    // null si no hay ninguna abierta
    private PartidaRedFrame partidaAbierta;        // null si estamos en la sala
    private long pausaIA = JugadorAutomatico.PAUSA_MS;

    // Constructores
    /**
     * @param cliente el cliente ya conectado y con la sesión iniciada
     */
    public SalaFrame(ClienteGo cliente) {
        super("Go en red - Sala");
        IconoPrograma.ponerEn(this);
        this.cliente = cliente;
        this.nombre = cliente.getNombre();
        String servidor = cliente.getServidor();
        int puerto = cliente.getPuerto();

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
        btnRapida.addActionListener(e -> partidaRapida());
        btnRetar.addActionListener(e -> retar());
        listaConectados.addListSelectionListener(e -> actualizarBotonRetar());
        actualizarBotonRetar();
        cmbVentaja.addActionListener(e -> txtKomi.setText(String.valueOf(
                cmbVentaja.getSelectedIndex() == 0 ? KOMI_POR_DEFECTO : KOMI_CON_VENTAJA)));
        btnUnirse.addActionListener(e -> enviarConPartidaElegida(Comando.JOIN));
        btnMirar.addActionListener(e -> enviarConPartidaElegida(Comando.WATCH));
        btnActualizar.addActionListener(e -> cliente.enviar(new Mensaje(Comando.STATS)));
        btnMisPartidas.addActionListener(e -> cliente.enviar(new Mensaje(Comando.HISTORY)));
        btnRanking.addActionListener(e -> verRanking());
        btnSalir.addActionListener(e -> salir());
        chkAutomatico.addActionListener(e -> actualizarNivel());

        // Unirse y Mirar solo tienen sentido con una partida seleccionada
        tablaPartidas.getSelectionModel().addListSelectionListener(e -> actualizarBotonesPartida());
        actualizarBotonesPartida();
        cmbNivel.setSelectedItem(NivelIA.NORMAL);
        actualizarNivel();

        cliente.enviar(new Mensaje(Comando.STATS));   // para rellenar "Mis estadísticas" al entrar

        // Al cerrar con la X, nos despedimos del servidor antes de que termine el programa
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cliente.cerrar();
            }
        });
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1060, 700);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);
    }

    // Metodos
    /** Lo que llega del servidor mientras estamos en la sala. */
    @Override
    public void recibir(Mensaje m) {
        switch (m.getComando()) {
            case PLAYERS -> mostrarConectados(m.getLista(0));
            case GAMES -> mostrarPartidas(m.getLista(0));
            case CHAT -> anadirMensaje(m.getCampo(0), m.getResto(1));
            case INFO -> anadirAviso(m.getResto(0));
            case ERROR -> {
                setBuscandoRival(false);   // si era la partida rápida la que ha fallado, se puede volver a pedir
                mostrarError(m.getResto(0));
            }
            case CHALLENGE -> responderReto(m);
            case CHALLENGE_DECLINE -> anadirAviso(m.getCampo(0) + " no ha aceptado tu reto.");
            case STATS -> setEstadisticas(m.getEntero(0), m.getEntero(1), m.getEntero(2), m.getEntero(3));
            case RANKING -> mostrarRanking(m.getLista(0));
            case HISTORY -> mostrarHistorial(m.getLista(0));
            case REPLAY -> mostrarRepeticion(m);
            case START -> abrirPartida(m);
            case REMATCH -> ofrecerRevancha(m.getCampo(0));
            case GAME_OVER -> {
                anadirAviso("Partida terminada: " + textoGanador(m.getCampo(0)) + " "
                        + textoMotivo(m.getCampo(1)) + ".");
                cliente.enviar(new Mensaje(Comando.STATS));
            }
            default -> { }   // el resto (MOVED, PASSED...) es de la ventana de partida
        }
    }

    /** Se ha cortado la conexión y se está intentando volver a entrar: se avisa en el chat y en el título. */
    @Override
    public void reconectando() {
        setTitle("Go en red - Sala (reconectando…)");
        anadirAviso("Se ha perdido la conexión con el servidor. Reconectando…");
    }

    /** Hemos vuelto a entrar: el servidor envía las listas y, si nos esperaba una partida, su START. */
    @Override
    public void reconectado() {
        setTitle("Go en red - Sala");
        anadirAviso("Conexión recuperada.");
        cliente.enviar(new Mensaje(Comando.STATS));
    }

    /**
     * Hemos vuelto a entrar con una partida abierta: su ventana se cierra (lo que mostraba puede
     * estar atrasado) y la sala vuelve a ser la pantalla actual. Si el servidor nos ha esperado,
     * enseguida llega START y la partida se abre de nuevo, al día y con la misma IA.
     *
     * @param automatico si en la partida estaba jugando la IA
     * @param nivel      el nivel de la IA elegido en la partida
     */
    void reconectadoDesdeLaPartida(boolean automatico, NivelIA nivel) {
        partidaAbierta = null;
        setModoAutomatico(automatico, nivel);
        cliente.setPantalla(this);
        setVisible(true);
        reconectado();
    }

    /** Se ha caído el servidor o la red: lo avisa y vuelve al login. */
    @Override
    public void conexionPerdida() {
        Dialogo.avisar(this, "Conexión perdida", "Se ha perdido la conexión con el servidor.");
        dispose();
        new LoginFrame().setVisible(true);
    }

    /** PLAYERS: cada elemento es [nombre, estado]. Nuestro nombre lleva "(tú)" delante del estado. */
    private void mostrarConectados(List<List<String>> jugadores) {
        String elegido = getJugadorElegido();
        List<String> lineas = new ArrayList<>();
        nombresConectados.clear();
        for (List<String> j : jugadores) {
            String quien = j.get(0);
            nombresConectados.add(quien);
            String yo = quien.equals(nombre) ? "  (tú)" : "";
            lineas.add(quien + yo + "  · " + textoEstadoJugador(j.get(1)));
        }
        setConectados(lineas);
        int posicion = nombresConectados.indexOf(elegido);   // se conserva el jugador elegido
        if (posicion >= 0) {
            listaConectados.setSelectedIndex(posicion);
        }
        actualizarBotonRetar();
    }

    /**
     * GAMES: cada elemento es [id, negras, blancas, tamaño, estado, tiempo principal, byo-yomi,
     * periodos, hándicap]. Conserva la partida elegida.
     */
    private void mostrarPartidas(List<List<String>> lista) {
        int elegida = getIdPartidaElegida();
        limpiarPartidas();
        for (List<String> g : lista) {
            ControlTiempo tiempo = g.size() < 8 ? ControlTiempo.SIN_LIMITE : new ControlTiempo(
                    Integer.parseInt(g.get(5)), Integer.parseInt(g.get(6)), Integer.parseInt(g.get(7)));
            anadirPartida(Integer.parseInt(g.get(0)), conGuion(g.get(1)), conGuion(g.get(2)),
                    Integer.parseInt(g.get(3)), g.size() < 9 ? 0 : Integer.parseInt(g.get(8)), tiempo,
                    textoEstadoPartida(g.get(4)));
        }
        for (int fila = 0; fila < modeloPartidas.getRowCount(); fila++) {
            if ((Integer) modeloPartidas.getValueAt(fila, 0) == elegida) {
                tablaPartidas.setRowSelectionInterval(fila, fila);
            }
        }
    }

    /** RANKING: cada elemento es [nombre, partidas, ganadas, Elo]. Abre la ventana del ranking. */
    private void mostrarRanking(List<List<String>> filas) {
        RankingDialog ranking = new RankingDialog(this);
        for (List<String> f : filas) {
            ranking.anadirFila(f.get(0), Integer.parseInt(f.get(1)), Integer.parseInt(f.get(2)),
                    Integer.parseInt(f.get(3)));
        }
        ranking.setVisible(true);
    }

    /**
     * HISTORY: abre la ventana con mis partidas. Al elegir una se pide su repetición (REPLAY)
     * y, cuando llega, mostrarRepeticion() la abre encima.
     */
    private void mostrarHistorial(List<List<String>> elementos) {
        List<PartidaHistorial> partidas = new ArrayList<>();
        try {
            for (List<String> e : elementos) {
                partidas.add(PartidaHistorial.desdeElemento(e));
            }
        } catch (IllegalArgumentException e) {
            Dialogo.avisar(this, "Mis partidas", "El servidor ha enviado un historial que no se entiende.");
            return;
        }
        HistorialDialog dialogo = new HistorialDialog(this, nombre, partidas);
        dialogo.setVerPartida(id -> cliente.enviar(new Mensaje(Comando.REPLAY, String.valueOf(id))));
        historialAbierto = dialogo;
        dialogo.setVisible(true);   // es modal: se queda aquí hasta que se cierra, pero siguen llegando mensajes
        historialAbierto = null;
    }

    /** REPLAY: abre la repetición encima del historial (o de la sala, si el historial ya se cerró). */
    private void mostrarRepeticion(Mensaje m) {
        Window padre = historialAbierto != null ? historialAbierto : this;
        RepeticionDialog dialogo;
        try {
            dialogo = new RepeticionDialog(padre, Repeticion.desdeMensaje(m));
        } catch (IllegalArgumentException e) {
            Dialogo.avisar(padre, "Repetición", "No se puede reproducir esa partida:\n" + e.getMessage());
            return;
        }
        repeticionAbierta = dialogo;
        dialogo.setVisible(true);
        repeticionAbierta = null;
    }

    /** ERROR: con el historial abierto se avisa encima de él (si no, no se vería); si no, en el chat. */
    private void mostrarError(String texto) {
        if (historialAbierto != null) {
            Dialogo.avisar(historialAbierto, "No se ha podido", texto);
        } else {
            anadirAviso("No se ha podido: " + texto);
        }
    }

    /** Cierra la repetición y el historial si están abiertos (al empezar una partida). */
    private void cerrarDialogos() {
        if (repeticionAbierta != null) {
            repeticionAbierta.dispose();
        }
        if (historialAbierto != null) {
            historialAbierto.dispose();
        }
    }

    /**
     * START: abre la ventana de la partida, que pasa a recibir los mensajes, y oculta la sala.
     * Si está marcado el modo automático, la partida empieza con la IA del nivel elegido.
     */
    private void abrirPartida(Mensaje m) {
        setBuscandoRival(false);
        cerrarDialogos();   // si llega el rival con Mis partidas abierto, se cierra para jugar
        PartidaRedFrame partida = new PartidaRedFrame(cliente, this, m, chkAutomatico.isSelected(),
                (NivelIA) cmbNivel.getSelectedItem(), pausaIA);
        partidaAbierta = partida;
        cliente.setPantalla(partida);
        partida.setVisible(true);
        setVisible(false);
    }

    /**
     * Estando en una partida ya terminada ha empezado otra (la revancha): se abre su ventana,
     * con la IA como estaba en la anterior.
     */
    void abrirOtraPartida(Mensaje start, boolean automatico, NivelIA nivel) {
        partidaAbierta = null;
        setModoAutomatico(automatico, nivel);
        abrirPartida(start);
    }

    /** El rival de la última partida pide la revancha y ya hemos vuelto a la sala: se pregunta. */
    private void ofrecerRevancha(String rival) {
        anadirAviso(rival + " quiere la revancha.");
        if (Dialogo.confirmar(this, "Revancha", rival + " quiere jugar la revancha, con los colores cambiados.",
                "Aceptar", "Ahora no")) {
            cliente.enviar(new Mensaje(Comando.REMATCH));
        }
    }

    /** Se ha cerrado la ventana de la partida: la sala vuelve a ser la pantalla actual. */
    public void volverDeLaPartida() {
        partidaAbierta = null;
        cliente.setPantalla(this);
        setVisible(true);
        cliente.enviar(new Mensaje(Comando.STATS));   // por si la partida ha cambiado las estadísticas
    }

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
    public void anadirPartida(int id, String negras, String blancas, int tamano, int handicap,
                              ControlTiempo tiempo, String estado) {
        // "19x19 +4": con 4 de ventaja
        String tablero = tamano + "x" + tamano + (handicap > 0 ? " +" + handicap : "");
        modeloPartidas.addRow(new Object[] {id, negras, blancas, tablero, tiempo, estado});
    }

    /** Añade un mensaje de un jugador al chat: "[hh:mm] autor: texto". */
    public void anadirMensaje(String autor, String texto) {
        anadirLinea(autor + ": " + texto);
    }

    /** Añade un aviso al chat (entradas, salidas, mensajes del sistema): "[hh:mm] · texto". */
    public void anadirAviso(String texto) {
        anadirLinea("· " + texto);
    }

    /** Barra superior: saludo, estado de la conexión y botones Mis partidas, Ranking y Salir. */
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
        chkSonido.setSelected(Preferencias.get().isSonido());
        chkSonido.addActionListener(e -> Preferencias.get().setSonido(chkSonido.isSelected()));
        derecha.add(chkSonido);
        btnAbrirSgf.setToolTipText("Ver una partida guardada en SGF (de este juego o de otro programa)");
        btnAbrirSgf.addActionListener(e -> RepeticionDialog.abrirSgf(this));
        derecha.add(btnAbrirSgf);
        derecha.add(btnMisPartidas);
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
        listaConectados.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        btnRetar.setToolTipText("Reta al jugador elegido con las opciones de \"Nueva partida\"");
        JPanel conectados = tarjeta(lblConectados, Tema.lista(listaConectados));
        conectados.add(btnRetar, BorderLayout.SOUTH);
        columna.add(conectados, BorderLayout.CENTER);
        return columna;
    }

    /** Centro: tarjeta de partidas abiertas (arriba) y chat de la sala (abajo). */
    private JPanel crearCentro() {
        tablaPartidas.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        int[] anchos = {40, 90, 90, 60, 120, 130};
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
        JScrollPane desplazamientoChat = Tema.desplazamiento(areaChat);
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
        nueva.add(aIzquierda(etiquetaSuave("Tiempo")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(cmbTiempo));
        nueva.add(Box.createVerticalStrut(10));
        nueva.add(aIzquierda(etiquetaSuave("Ventaja de las negras")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(cmbVentaja));
        nueva.add(Box.createVerticalStrut(10));
        nueva.add(aIzquierda(etiquetaSuave("Komi")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(txtKomi));
        nueva.add(Box.createVerticalStrut(14));
        nueva.add(aIzquierda(chkAutomatico));
        nueva.add(Box.createVerticalStrut(8));
        nueva.add(aIzquierda(etiquetaSuave("Nivel de la IA")));
        nueva.add(Box.createVerticalStrut(4));
        nueva.add(aIzquierda(cmbNivel));
        nueva.add(Box.createVerticalStrut(8));
        nueva.add(aIzquierda(lblErrorNueva));
        nueva.add(Box.createVerticalGlue());
        btnRapida.setToolTipText("El servidor te busca un rival de tu nivel para ese tablero y ese tiempo");
        nueva.add(aIzquierda(btnRapida));
        nueva.add(Box.createVerticalStrut(8));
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

    /**
     * Envía lo escrito en el chat. No se pinta aquí: se pinta cuando el servidor lo reenvía,
     * así todos ven los mensajes en el mismo orden.
     */
    private void enviarChat() {
        String texto = txtChat.getText().trim();
        if (texto.isEmpty()) {
            return;
        }
        cliente.enviar(new Mensaje(Comando.CHAT, texto));
        txtChat.setText("");
    }

    /**
     * Lee las opciones de "Nueva partida" tal como van en CREATE: tamaño, komi, color, los tres
     * campos del tiempo y el hándicap. Si el komi no vale, lo avisa junto al botón.
     *
     * @return las opciones, o null si el komi no es válido
     */
    private List<String> leerOpciones() {
        double komi;
        try {
            komi = Double.parseDouble(txtKomi.getText().trim().replace(',', '.'));   // acepta 7,5 y 7.5
        } catch (NumberFormatException e) {
            lblErrorNueva.setText("El komi debe ser un número.");
            return null;
        }
        if (komi < 0 || komi > KOMI_MAXIMO) {
            lblErrorNueva.setText("El komi debe estar entre 0 y " + (int) KOMI_MAXIMO + ".");
            return null;
        }
        if (komi * 2 != Math.rint(komi * 2)) {
            lblErrorNueva.setText("El komi va de 0,5 en 0,5.");
            return null;
        }
        lblErrorNueva.setText(" ");
        int tamano = TAMANOS[cmbTablero.getSelectedIndex()];
        ControlTiempo tiempo = TIEMPOS[cmbTiempo.getSelectedIndex()];
        return List.of(String.valueOf(tamano), Protocol.formatearDecimal(komi),
                COLORES[cmbColor.getSelectedIndex()], String.valueOf(tiempo.getPrincipalS()),
                String.valueOf(tiempo.getByoyomiS()), String.valueOf(tiempo.getPeriodos()),
                String.valueOf(cmbVentaja.getSelectedIndex() == 0 ? 0 : cmbVentaja.getSelectedIndex() + 1));
    }

    /** Comprueba el komi y pide al servidor que cree la partida. */
    private void crearPartida() {
        List<String> opciones = leerOpciones();
        if (opciones != null) {
            cliente.enviar(new Mensaje(Comando.CREATE, opciones.toArray(new String[0])));
        }
    }

    /** Reta al jugador elegido en la lista de conectados, con las opciones de "Nueva partida". */
    private void retar() {
        String rival = getJugadorElegido();
        List<String> opciones = leerOpciones();
        if (rival == null || rival.equals(nombre) || opciones == null) {
            return;
        }
        List<String> campos = new ArrayList<>();
        campos.add(rival);
        campos.addAll(opciones);
        cliente.enviar(new Mensaje(Comando.CHALLENGE, campos.toArray(new String[0])));
    }

    /**
     * CHALLENGE|retador|tamaño|komi|color del retador|tiempo (3 campos)|hándicap: alguien nos
     * reta. Se pregunta y se contesta al servidor.
     */
    private void responderReto(Mensaje m) {
        String retador = m.getCampo(0);
        ControlTiempo tiempo = new ControlTiempo(m.getEntero(4), m.getEntero(5), m.getEntero(6));
        int handicap = m.getEntero(7);
        String miColor = switch (m.getCampo(3)) {
            case "NEGRA" -> "Tú llevas blancas.";
            case "BLANCA" -> "Tú llevas negras.";
            default -> "Los colores se sortean.";
        };
        String texto = retador + " te reta a una partida:\n" + m.getCampo(1) + "x" + m.getCampo(1)
                + ", komi " + m.getCampo(2).replace('.', ',') + ", " + tiempo.toString().toLowerCase()
                + (handicap > 0 ? ", " + handicap + " piedras de ventaja para las negras" : "") + ".\n" + miColor;
        anadirAviso(retador + " te ha retado.");
        boolean acepta = Dialogo.confirmar(this, "Reto de " + retador, texto, "Aceptar", "Rechazar");
        cliente.enviar(new Mensaje(acepta ? Comando.CHALLENGE_ACCEPT : Comando.CHALLENGE_DECLINE, retador));
    }

    /**
     * Botón "Partida rápida": pide al servidor un rival de nuestro nivel para el tablero y el
     * tiempo elegidos (el komi, el color y la ventaja no se eligen). Si ya se estaba buscando,
     * deja de buscar.
     */
    private void partidaRapida() {
        if (buscandoRival) {
            cliente.enviar(new Mensaje(Comando.QUICK_CANCEL));
            setBuscandoRival(false);
            return;
        }
        ControlTiempo tiempo = TIEMPOS[cmbTiempo.getSelectedIndex()];
        cliente.enviar(new Mensaje(Comando.QUICK, String.valueOf(TAMANOS[cmbTablero.getSelectedIndex()]),
                String.valueOf(tiempo.getPrincipalS()), String.valueOf(tiempo.getByoyomiS()),
                String.valueOf(tiempo.getPeriodos())));
        setBuscandoRival(true);
    }

    /** Mientras se busca rival, el botón sirve para cancelar. */
    private void setBuscandoRival(boolean buscando) {
        this.buscandoRival = buscando;
        btnRapida.setText(buscando ? "Cancelar búsqueda" : "Partida rápida");
        btnRapida.setBackground(buscando ? Tema.BOTON_ROJO : Tema.BOTON);
    }

    /** @return el nombre del jugador elegido en la lista de conectados, o null si no hay ninguno */
    private String getJugadorElegido() {
        int posicion = listaConectados.getSelectedIndex();
        return posicion >= 0 && posicion < nombresConectados.size() ? nombresConectados.get(posicion) : null;
    }

    /** Solo se puede retar con otro jugador elegido en la lista. */
    private void actualizarBotonRetar() {
        String elegido = getJugadorElegido();
        boolean sePuede = elegido != null && !elegido.equals(nombre);
        btnRetar.setEnabled(sePuede);
        btnRetar.setBackground(sePuede ? Tema.BOTON : Tema.BOTON_APAGADO);
    }

    /** Envía JOIN o WATCH con el número de la partida elegida en la tabla. */
    private void enviarConPartidaElegida(Comando comando) {
        int id = getIdPartidaElegida();
        if (id >= 0) {
            cliente.enviar(new Mensaje(comando, String.valueOf(id)));
        }
    }

    /** @return el número de la partida elegida en la tabla, o -1 si no hay ninguna */
    private int getIdPartidaElegida() {
        int fila = tablaPartidas.getSelectedRow();
        return fila < 0 ? -1 : (Integer) modeloPartidas.getValueAt(fila, 0);
    }

    /** "en sala", "jugando" o "mirando". */
    private static String textoEstadoJugador(String estado) {
        if (estado.equals(Protocol.ESTADO_JUGANDO)) {
            return "jugando";
        }
        return estado.equals(Protocol.ESTADO_MIRANDO) ? "mirando" : "en sala";
    }

    /** "Esperando rival", "En juego" o "Recuento". */
    private static String textoEstadoPartida(String estado) {
        if (estado.equals(Protocol.PARTIDA_ESPERANDO)) {
            return "Esperando rival";
        }
        return estado.equals(Protocol.PARTIDA_RECUENTO) ? "Recuento" : "En juego";
    }

    /** "ganan negras", "ganan blancas" o "empate". */
    private static String textoGanador(String ganador) {
        if (ganador.equals(Piedra.NEGRA.name())) {
            return "ganan negras";
        }
        return ganador.equals(Piedra.BLANCA.name()) ? "ganan blancas" : "empate";
    }

    /** "por puntos", "por abandono", "por tiempo" o "por desconexión". */
    private static String textoMotivo(String motivo) {
        return switch (motivo) {
            case Protocol.MOTIVO_PUNTOS -> "por puntos";
            case Protocol.MOTIVO_ABANDONO -> "por abandono";
            case Protocol.MOTIVO_TIEMPO -> "por tiempo";
            default -> "por desconexión";
        };
    }

    /** Un nombre vacío (falta el rival) se muestra como "—". */
    private static String conGuion(String texto) {
        return texto.isEmpty() ? "—" : texto;
    }

    /** Activa Unirse y Mirar solo si hay una partida seleccionada. */
    private void actualizarBotonesPartida() {
        boolean haySeleccion = tablaPartidas.getSelectedRow() >= 0;
        btnUnirse.setEnabled(haySeleccion);
        btnMirar.setEnabled(haySeleccion);
        btnUnirse.setBackground(haySeleccion ? Tema.BOTON_VERDE : Tema.BOTON_APAGADO);
        btnMirar.setBackground(haySeleccion ? Tema.BOTON : Tema.BOTON_APAGADO);
    }

    /** El nivel de la IA solo se puede elegir con el modo automático marcado. */
    private void actualizarNivel() {
        cmbNivel.setEnabled(chkAutomatico.isSelected());
    }

    /** Pide el ranking al servidor; la ventana se abre cuando llega la respuesta (RANKING). */
    private void verRanking() {
        cliente.enviar(new Mensaje(Comando.RANKING));
    }

    /** Se despide del servidor, cierra la sala y vuelve a la ventana de login. */
    private void salir() {
        cliente.cerrar();
        dispose();
        new LoginFrame().setVisible(true);
    }

    // Getters
    /** @return la ventana de la partida en curso (vacío si estamos en la sala) */
    Optional<PartidaRedFrame> getPartida() {
        return Optional.ofNullable(partidaAbierta);
    }

    /** Marca o desmarca el modo automático y elige el nivel, como haría el jugador. */
    void setModoAutomatico(boolean activo, NivelIA nivel) {
        chkAutomatico.setSelected(activo);
        cmbNivel.setSelectedItem(nivel);
        actualizarNivel();
    }

    /** Para los tests: elige a un jugador de la lista de conectados y pulsa Retar. */
    void retarA(String rival) {
        listaConectados.setSelectedIndex(nombresConectados.indexOf(rival));
        btnRetar.doClick();
    }

    /** Para los tests: pulsa el botón de la partida rápida (buscar o cancelar). */
    void pulsarPartidaRapida() {
        btnRapida.doClick();
    }

    /** @return true si hemos pedido partida rápida y aún no hay rival */
    boolean isBuscandoRival() {
        return buscandoRival;
    }

    /** Para los tests: elige el tiempo de la partida nueva (una posición de la lista de tiempos). */
    void setTiempoElegido(int posicion) {
        cmbTiempo.setSelectedIndex(posicion);
    }

    /** Para los tests: pausa mínima por jugada de la IA en las partidas que se abran (0 = sin pausa). */
    void setPausaIA(long pausaMs) {
        this.pausaIA = pausaMs;
    }
}
