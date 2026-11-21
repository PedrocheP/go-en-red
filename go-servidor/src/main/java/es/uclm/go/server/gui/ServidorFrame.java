package es.uclm.go.server.gui;

import es.uclm.go.common.gui.IconoPrograma;
import es.uclm.go.common.protocol.VersionPrograma;
import es.uclm.go.common.gui.BoardPanel;
import es.uclm.go.common.gui.Dialogo;
import es.uclm.go.common.gui.HistorialDialog;
import es.uclm.go.common.gui.RankingDialog;
import es.uclm.go.common.gui.RepeticionDialog;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.ItemEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.common.protocol.Tls;
import es.uclm.go.server.ConfiguracionServidor;
import es.uclm.go.server.ServidorWeb;
import es.uclm.go.server.CertificadoServidor;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.ServidorSinVentana;
import es.uclm.go.server.RegistroServidor;
import es.uclm.go.server.ResumenPartida;
import es.uclm.go.server.SalaListener;
import es.uclm.go.server.datos.ConexionBD;
import es.uclm.go.server.datos.ErrorBaseDatos;
import es.uclm.go.server.datos.Estadisticas;
import es.uclm.go.server.datos.FichaJugador;
import es.uclm.go.server.datos.RepositorioMySQL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Optional;

/**
 * Ventana del servidor: estado, jugadores conectados, partidas en curso, registro de actividad
 * y datos de los jugadores registrados en la BBDD (ficha, eliminar y ranking).
 * Es el oyente de la Sala: los avisos le llegan desde los hilos de los clientes y los
 * pasa al hilo de Swing con SwingUtilities.invokeLater antes de tocar ningún componente.
 */
public final class ServidorFrame extends JFrame implements SalaListener {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(ServidorFrame.class);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    /** Cada cuánto se apunta una muestra en la gráfica de actividad. */
    private static final int MUESTRA_ACTIVIDAD_MS = 30_000;
    /** Cada cuánto se actualiza el estado del pool de conexiones. */
    private static final int REFRESCO_POOL_MS = 2_000;
    private static final String VISTA_LISTA = "lista";
    private static final String VISTA_TABLEROS = "tableros";
    private static final int LADO_MINIATURA = 190;

    // Atributos
    private final GoServer servidor;
    private boolean escuchando;
    private boolean bbddConectada;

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
    private final JButton btnHistorial = Tema.boton("Ver historial", Tema.BOTON);
    private final JButton btnRanking = Tema.boton("Ver ranking", Tema.BOTON);
    private final JButton btnEliminar = Tema.boton("Eliminar jugador", Tema.BOTON_ROJO);

    // Partidas en directo, actividad y pool
    private final java.awt.CardLayout vistas = new java.awt.CardLayout();
    private final JPanel panelVistas = new JPanel(vistas);
    private final JPanel panelTableros = new JPanel(new java.awt.GridLayout(0, 3, 10, 10));
    private final Map<Integer, Miniatura> miniaturas = new java.util.LinkedHashMap<>();
    private final JButton btnVerLista = Tema.boton("Lista", Tema.BOTON);
    private final JButton btnVerTableros = Tema.boton("Tableros", Tema.BOTON);
    private final GraficaActividad actividad = new GraficaActividad();
    private final JLabel lblPool = Tema.texto(" ", Tema.NORMAL.deriveFont(12f));
    private ConexionBD bd;                 // null si no se ha indicado (los tests)
    private boolean conBots = true;
    private ServidorWeb web;               // null si no se ofrece la página web (--web)
    private int ultimosConectados;
    private int ultimasPartidas;

    // Constructores
    /**
     * Crea la ventana. El servidor se arranca después, con arrancarServidor().
     *
     * @param servidor el servidor que muestra esta ventana
     */
    public ServidorFrame(GoServer servidor) {
        super("Servidor de Go " + VersionPrograma.get());
        IconoPrograma.ponerEn(this);
        this.servidor = servidor;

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
        btnHistorial.addActionListener(e -> verHistorial());
        btnRanking.addActionListener(e -> verRanking());
        btnDetener.addActionListener(e -> detener());

        setEstado(false, false);
        actualizarFichaVacia();
        btnVerLista.addActionListener(e -> verVista(false));
        btnVerTableros.addActionListener(e -> verVista(true));
        verVista(false);
        new javax.swing.Timer(MUESTRA_ACTIVIDAD_MS, e -> actividad.anadir(ultimosConectados, ultimasPartidas)).start();
        new javax.swing.Timer(REFRESCO_POOL_MS, e -> mostrarPool()).start();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1120, 660);
        setMinimumSize(new Dimension(950, 560));
        setLocationRelativeTo(null);
    }

    // Metodos
    /**
     * Punto de entrada del servidor. Lee la configuración (argumentos, variables de entorno,
     * servidor.properties; ver ConfiguracionServidor) y, con {@code --sin-ventana} o en un equipo
     * sin pantalla, arranca sin ventana. Si no, comprueba que MySQL responde, abre la ventana en el
     * hilo de Swing y empieza a escuchar. Sin base de datos no arranca: avisa y se cierra.
     * Como en la práctica, un número suelto como argumento es el puerto (por defecto, 5000).
     */
    public static void main(String[] args) {
        ConfiguracionServidor config;
        try {
            config = ConfiguracionServidor.leer(args);
        } catch (IllegalArgumentException e) {
            if (GraphicsEnvironment.isHeadless() || List.of(args).contains("--sin-ventana")) {
                System.err.println(e.getMessage());
                System.exit(2);
            }
            avisarYSalir(e.getMessage());
            return;
        }
        if (config.isVersion()) {
            System.out.println(VersionPrograma.descripcion());
            return;
        }
        if (config.isAyuda()) {
            System.out.println(VersionPrograma.descripcion() + "\n\n" + ConfiguracionServidor.textoAyuda());
            return;
        }
        if (!config.isVentana() || GraphicsEnvironment.isHeadless()) {
            System.exit(ServidorSinVentana.ejecutar(config));
        }
        RegistroServidor.activarFichero(Path.of(config.getCarpetaLogs()));
        ConexionBD bd;
        try {
            bd = new ConexionBD(config.getBaseDeDatos());
        } catch (IllegalStateException e) {
            avisarYSalir(e.getMessage());
            return;
        }
        if (!bd.probar()) {
            avisarYSalir("No se puede conectar con MySQL en " + bd.getUrl() + ".\n"
                    + "Comprueba que MySQL está arrancado y que se ha ejecutado el script "
                    + "sql/juego_go.sql.");
            return;
        }
        // Al terminar el programa (botón Detener, cerrar la ventana...) se cierran las conexiones con MySQL
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            bd.cerrar();
            RegistroServidor.desactivarFichero();   // escribe las líneas que queden por guardar
        }, "Cierre del servidor"));
        GoServer servidor = new GoServer(config.getPuerto(), new RepositorioMySQL(bd));
        servidor.setMaximoConexiones(config.getMaximoConexiones());
        servidor.setProxyProtocol(config.isProxyProtocol());
        try {
            CertificadoServidor.prepararTls(servidor, config);
        } catch (IOException e) {
            avisarYSalir("No se puede preparar el cifrado TLS:\n" + e.getMessage());
            return;
        }
        SwingUtilities.invokeLater(() -> {
            ServidorFrame ventana = new ServidorFrame(servidor);
            ventana.setConexionBD(bd);
            ventana.setConBots(config.isBots());
            if (config.getPuertoWeb() > 0) {
                ventana.setServidorWeb(new ServidorWeb(config.getPuertoWeb(), Path.of(config.getCarpetaWeb()),
                        config.getPuertoPublico(), servidor));
            }
            ventana.setVisible(true);
            ventana.arrancarServidor();
            config.avisoContrasenaDesarrollo().ifPresent(aviso -> ventana.registrar("Aviso: " + aviso));
        });
    }

    /** Si al arrancar entran los bots residentes (por defecto, sí). */
    void setConBots(boolean conBots) {
        this.conBots = conBots;
    }

    /** La página web (cliente web y descargas) que se abre junto con el servidor, o null si no hay. */
    void setServidorWeb(ServidorWeb web) {
        this.web = web;
    }

    /** Abre la página web, si se ha pedido. Si su puerto está ocupado, el juego sigue sin ella. */
    private void arrancarWeb() {
        if (web == null) {
            return;
        }
        try {
            web.iniciar();
            registrar("Página web en el puerto " + web.getPuerto() + " (http://localhost:" + web.getPuerto() + "/)");
        } catch (IOException e) {
            LOG.error("No se pudo abrir el puerto {} de la página web: {}", web.getPuerto(), e.toString());
            registrar("No se pudo abrir el puerto " + web.getPuerto() + " de la página web: " + e.getMessage());
            web = null;
        }
    }

    /** Muestra un aviso (sin ventana del servidor detrás) y cierra el programa al aceptarlo. */
    private static void avisarYSalir(String texto) {
        LOG.error("El servidor no puede arrancar: {}", texto);
        SwingUtilities.invokeLater(() -> {
            Dialogo.avisar(null, "Servidor de Go", texto);
            System.exit(1);
        });
    }

    /** Abre el puerto y se apunta como oyente de la sala. Si el puerto está ocupado, lo avisa. */
    private void arrancarServidor() {
        try {
            servidor.iniciar();
            setEstado(true, true);
            registrar("Servidor iniciado en el puerto " + servidor.getPuerto() + " (datos en MySQL)");
            if (servidor.getModoTls() != GoServer.ModoTls.NO) {
                registrar("Cifrado TLS " + (servidor.getModoTls() == GoServer.ModoTls.OBLIGATORIO
                        ? "obligatorio" : "admitido") + ". Huella del certificado: " + servidor.getHuella());
            }
            if (servidor.isProxyProtocol()) {
                registrar("PROXY protocol activado: solo se admiten conexiones que pasen por el proxy");
            }
            // Los bots entran en segundo plano: usan la base de datos y la ventana no debe esperar
            if (conBots) {
                Thread.ofVirtual().name("Entrada de los bots").start(servidor::anadirBots);
            }
            arrancarWeb();
        } catch (IOException e) {
            setEstado(false, true);
            LOG.error("No se pudo abrir el puerto {}: {}", servidor.getPuerto(), e.toString());
            registrar("No se pudo abrir el puerto " + servidor.getPuerto() + ": " + e.getMessage());
            Dialogo.avisar(this, "Servidor de Go",
                    "No se puede abrir el puerto " + servidor.getPuerto() + ".\n¿Hay otro servidor abierto?");
        }
        servidor.getSala().setOyente(this);
    }

    /** Aviso de la Sala (desde el hilo de un cliente): la pinta en el hilo de Swing. */
    @Override
    public void salaCambiada(Map<String, String> conectados, List<ResumenPartida> partidas) {
        SwingUtilities.invokeLater(() -> mostrarSala(conectados, partidas));
    }

    /** Quiere los tableros en cada aviso: los dibuja en la vista "Tableros". */
    @Override
    public boolean conTableros() {
        return true;
    }

    /**
     * Indica la conexión con MySQL, para enseñar el estado de su pool.
     *
     * @param bd la conexión del servidor
     */
    public void setConexionBD(ConexionBD bd) {
        this.bd = bd;
        mostrarPool();
    }

    /** "Pool MySQL: 1 en uso · 2 libres (máx. 10)", o nada si no hay conexión indicada. */
    private void mostrarPool() {
        if (bd == null) {
            return;
        }
        int esperando = bd.getHilosEsperando();
        lblPool.setText("Pool MySQL: " + bd.getConexionesEnUso() + " en uso · " + bd.getConexionesLibres()
                + " libres (máx. " + bd.getPoolMaximo() + ")"
                + (esperando > 0 ? " · " + esperando + " esperando" : ""));
        lblPool.setForeground(esperando > 0 ? Tema.ERROR : Tema.TEXTO_SUAVE);
    }

    /** Cambia entre la tabla de partidas y sus tableros en directo. */
    private void verVista(boolean tableros) {
        vistas.show(panelVistas, tableros ? VISTA_TABLEROS : VISTA_LISTA);
        btnVerLista.setEnabled(tableros);
        btnVerLista.setBackground(tableros ? Tema.BOTON : Tema.BOTON_APAGADO);
        btnVerTableros.setEnabled(!tableros);
        btnVerTableros.setBackground(tableros ? Tema.BOTON_APAGADO : Tema.BOTON);
    }

    /**
     * Pone al día las miniaturas: una por partida con rival, reutilizando las que ya había
     * (así no se crean componentes nuevos en cada jugada).
     */
    private void mostrarTableros(List<ResumenPartida> partidas) {
        java.util.Set<Integer> siguen = new java.util.HashSet<>();
        boolean cambiaLaLista = false;
        for (ResumenPartida r : partidas) {
            if (r.getPosicion() == null || r.getBlancas().isEmpty() || r.getNegras().isEmpty()) {
                continue;   // esperando rival: aún no hay nada que ver
            }
            siguen.add(r.getId());
            Miniatura m = miniaturas.get(r.getId());
            if (m == null) {
                m = new Miniatura(r);
                miniaturas.put(r.getId(), m);
                cambiaLaLista = true;
            }
            m.actualizar(r);
        }
        cambiaLaLista |= miniaturas.keySet().retainAll(siguen);
        if (cambiaLaLista) {
            panelTableros.removeAll();
            for (Miniatura m : miniaturas.values()) {
                panelTableros.add(m);
            }
            if (miniaturas.isEmpty()) {
                JLabel nada = Tema.texto("No hay partidas en juego.", Tema.NORMAL);
                nada.setForeground(Tema.TEXTO_SUAVE);
                panelTableros.add(nada);
            }
            panelTableros.revalidate();
            panelTableros.repaint();
        }
    }

    /** Muestra la foto de la sala: conectados, partidas, registrados y la ficha elegida. */
    private void mostrarSala(Map<String, String> conectados, List<ResumenPartida> partidas) {
        ultimosConectados = conectados.size();
        ultimasPartidas = partidas.size();
        mostrarTableros(partidas);
        List<String> lineas = new ArrayList<>();
        for (Map.Entry<String, String> entrada : conectados.entrySet()) {
            lineas.add(entrada.getKey() + "  · " + textoEstado(entrada.getValue()));
        }
        setConectados(lineas);

        limpiarPartidas();
        for (ResumenPartida r : partidas) {
            anadirPartida(r.getId(), conGuion(r.getNegras()), conGuion(r.getBlancas()), r.getTamano(),
                    r.getJugada(), textoTurno(r));
        }
        refrescarRegistrados();
    }

    /** Indicadores de la cabecera: verde si funciona, rojo si no. */
    public void setEstado(boolean escuchando, boolean bbddConectada) {
        this.escuchando = escuchando;
        this.bbddConectada = bbddConectada;
        lblEstadoServidor.setText("   ●  " + (escuchando ? "Escuchando en el puerto " + servidor.getPuerto()
                + textoTls() : "Servidor detenido"));
        lblEstadoServidor.setToolTipText(servidor.getHuella().isEmpty() ? null
                : "Huella SHA-256 del certificado: " + servidor.getHuella());
        lblEstadoServidor.setForeground(escuchando ? Tema.OK : Tema.ERROR);
        lblEstadoBBDD.setText("     ●  " + (bbddConectada ? "BBDD conectada" : "BBDD sin conexión"));
        lblEstadoBBDD.setForeground(bbddConectada ? Tema.OK : Tema.ERROR);
    }

    /** @return " · TLS" (y si es obligatorio) para la cabecera, o "" sin cifrado */
    private String textoTls() {
        return switch (servidor.getModoTls()) {
            case NO -> "";
            case ADMITIDO -> " · TLS " + Tls.huellaCorta(servidor.getHuella());
            case OBLIGATORIO -> " · solo TLS " + Tls.huellaCorta(servidor.getHuella());
        };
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

    /**
     * Añade una línea al registro de actividad: "hh:mm:ss  texto". Se puede llamar desde
     * cualquier hilo: si no es el de Swing, se lo pasa a él.
     */
    @Override
    public void registrar(String texto) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> registrar(texto));
            return;
        }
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
        JPanel grafica = tarjeta(Tema.encabezado("Actividad (última hora)"), actividad);
        lblPool.setForeground(Tema.TEXTO_SUAVE);
        grafica.add(lblPool, BorderLayout.SOUTH);
        JPanel columna = new JPanel(new BorderLayout(0, 14));
        columna.setOpaque(false);
        columna.setPreferredSize(new Dimension(220, 0));
        columna.add(conectados, BorderLayout.CENTER);
        columna.add(grafica, BorderLayout.SOUTH);
        return columna;
    }

    /** Centro: tabla de partidas (arriba) y registro de actividad (abajo). */
    private JPanel crearCentro() {
        int[] anchos = {40, 90, 90, 65, 60, 130};
        for (int i = 0; i < anchos.length; i++) {
            tablaPartidas.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tablaPartidas.getColumnModel().getColumn(0).setMaxWidth(anchos[0]);

        areaRegistro.setEditable(false);
        areaRegistro.setLineWrap(true);         // las líneas largas (errores de la BBDD) se parten
        areaRegistro.setWrapStyleWord(true);    // por palabras, no por la mitad
        areaRegistro.setBackground(Tema.CAMPO);
        areaRegistro.setForeground(Tema.TEXTO_SUAVE);
        areaRegistro.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));   // letra de ancho fijo: columnas alineadas
        areaRegistro.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane desplazamiento = Tema.desplazamiento(areaRegistro);
        JPanel registro = tarjeta(Tema.encabezado("Registro de actividad"), desplazamiento);
        registro.setPreferredSize(new Dimension(0, 190));

        JPanel centro = new JPanel(new BorderLayout(0, 14));
        centro.setOpaque(false);
        panelTableros.setOpaque(false);
        JPanel envoltorio = new JPanel(new BorderLayout());   // las miniaturas arriba, sin estirarse
        envoltorio.setOpaque(false);
        envoltorio.add(panelTableros, BorderLayout.NORTH);
        JScrollPane desplazamientoTableros = Tema.desplazamiento(envoltorio);
        desplazamientoTableros.getVerticalScrollBar().setUnitIncrement(16);
        panelVistas.setOpaque(false);
        panelVistas.add(Tema.tabla(tablaPartidas), VISTA_LISTA);
        panelVistas.add(desplazamientoTableros, VISTA_TABLEROS);
        JPanel cabeceraPartidas = new JPanel(new BorderLayout());
        cabeceraPartidas.setOpaque(false);
        cabeceraPartidas.add(Tema.encabezado("Partidas"), BorderLayout.WEST);
        JPanel botonesVista = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        botonesVista.setOpaque(false);
        botonesVista.add(btnVerLista);
        botonesVista.add(btnVerTableros);
        cabeceraPartidas.add(botonesVista, BorderLayout.EAST);
        Tarjeta tarjetaPartidas = new Tarjeta();
        tarjetaPartidas.setLayout(new BorderLayout(0, 8));
        tarjetaPartidas.add(cabeceraPartidas, BorderLayout.NORTH);
        tarjetaPartidas.add(panelVistas, BorderLayout.CENTER);
        centro.add(tarjetaPartidas, BorderLayout.CENTER);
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
        ficha.add(aIzquierda(btnHistorial));
        ficha.add(Box.createVerticalStrut(8));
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

    /** Muestra la ficha del jugador elegido, con sus fechas como "02/11/2026 15:48". */
    private void jugadorSeleccionado() {
        String nombre = (String) cmbJugadores.getSelectedItem();
        if (nombre == null) {
            return;
        }
        Optional<FichaJugador> datos;
        try {
            datos = servidor.getSala().getRepositorio().getFicha(nombre);
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            return;
        }
        if (datos.isPresent()) {
            FichaJugador ficha = datos.get();
            Estadisticas e = ficha.getEstadisticas();
            mostrarFicha(FECHA.format(ficha.getFechaRegistro()),
                    ficha.getUltimoAcceso().map(FECHA::format).orElse("—"),
                    e.getPartidas(), e.getGanadas(), e.getPerdidas(), e.getEmpatadas(), e.getElo());
        }
    }

    /**
     * Actualiza el combobox si han cambiado los registrados (conservando el elegido)
     * y refresca la ficha, por si acaba de terminar una partida suya.
     */
    private void refrescarRegistrados() {
        List<String> nombres;
        try {
            nombres = servidor.getSala().getRepositorio().getNombres();
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            return;
        }
        bbddRecuperada();
        List<String> actuales = new ArrayList<>();
        for (int i = 0; i < cmbJugadores.getItemCount(); i++) {
            actuales.add(cmbJugadores.getItemAt(i));
        }
        if (!nombres.equals(actuales)) {
            String elegido = (String) cmbJugadores.getSelectedItem();
            setJugadoresRegistrados(nombres);
            if (elegido != null && nombres.contains(elegido)) {
                cmbJugadores.setSelectedItem(elegido);
            }
        }
        jugadorSeleccionado();
    }

    /** "en sala", "jugando" o "mirando". */
    private static String textoEstado(String estado) {
        if (estado.equals(Protocol.ESTADO_JUGANDO)) {
            return "jugando";
        }
        return estado.equals(Protocol.ESTADO_MIRANDO) ? "mirando" : "en sala";
    }

    /** Columna "Turno" de la tabla: "Esperando rival", "Recuento", "Negras" o "Blancas". */
    private static String textoTurno(ResumenPartida r) {
        if (r.getEstado().equals(Protocol.PARTIDA_ESPERANDO)) {
            return "Esperando rival";
        }
        if (r.getEstado().equals(Protocol.PARTIDA_RECUENTO)) {
            return "Recuento";
        }
        return r.getTurno() == Piedra.NEGRA ? "Negras" : "Blancas";
    }

    /** Un nombre vacío (falta el rival) se muestra como "—". */
    private static String conGuion(String nombre) {
        return nombre.isEmpty() ? "—" : nombre;
    }

    /** Pide confirmación y elimina el jugador elegido. No se puede si está conectado. */
    private void eliminarJugador() {
        String nombre = (String) cmbJugadores.getSelectedItem();
        if (nombre == null) {
            return;   // el combobox está vacío
        }
        if (!Dialogo.confirmar(this, "Eliminar jugador",
                "¿Eliminar a " + nombre + "? Sus partidas se conservan en el historial.",
                "Eliminar", "Cancelar")) {
            return;
        }
        boolean eliminado;
        try {
            eliminado = servidor.getSala().eliminarJugador(nombre);
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            Dialogo.avisar(this, "Eliminar jugador", "No se puede eliminar: la base de datos no responde.");
            return;
        }
        if (!eliminado) {
            Dialogo.avisar(this, "Eliminar jugador",
                    nombre + " está conectado: no se puede eliminar mientras juega.");
            return;
        }
        cmbJugadores.removeItem(nombre);   // el registro lo escribe la Sala al eliminarlo
        actualizarFichaVacia();
    }

    /** Si ya no queda nadie en el combobox, vacía la ficha y desactiva Ver historial y Eliminar. */
    private void actualizarFichaVacia() {
        boolean vacio = cmbJugadores.getItemCount() == 0;
        btnEliminar.setEnabled(!vacio);
        btnEliminar.setBackground(vacio ? Tema.BOTON_APAGADO : Tema.BOTON_ROJO);
        btnHistorial.setEnabled(!vacio);
        btnHistorial.setBackground(vacio ? Tema.BOTON_APAGADO : Tema.BOTON);
        if (vacio) {
            for (JLabel l : new JLabel[] {lblRegistrado, lblUltimoAcceso, lblPartidas, lblGanadas,
                    lblPerdidas, lblEmpatadas, lblPorcentaje, lblElo}) {
                l.setText("-");
            }
        }
    }

    /** Abre el historial del jugador elegido; desde él se pueden ver sus partidas de nuevo. */
    private void verHistorial() {
        String nombre = (String) cmbJugadores.getSelectedItem();
        if (nombre == null) {
            return;
        }
        List<PartidaHistorial> partidas;
        try {
            partidas = servidor.getSala().getRepositorio().historial(nombre, Protocol.MAXIMO_HISTORIAL);
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            Dialogo.avisar(this, "Historial", "No se puede leer el historial: la base de datos no responde.");
            return;
        }
        HistorialDialog dialogo = new HistorialDialog(this, nombre, partidas);
        dialogo.setVerPartida(id -> verRepeticion(dialogo, id));
        dialogo.setVisible(true);
    }

    /** Lee una partida de la BBDD y abre su repetición encima de la ventana indicada. */
    private void verRepeticion(Window padre, int id) {
        Optional<Repeticion> repeticion;
        try {
            repeticion = servidor.getSala().getRepositorio().getRepeticion(id);
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            Dialogo.avisar(padre, "Repetición", "No se puede leer la partida: la base de datos no responde.");
            return;
        }
        if (repeticion.isEmpty()) {
            Dialogo.avisar(padre, "Repetición", "La partida " + id + " ya no existe.");
            return;
        }
        try {
            new RepeticionDialog(padre, repeticion.get()).setVisible(true);
        } catch (IllegalArgumentException e) {
            Dialogo.avisar(padre, "Repetición", "No se puede reproducir la partida " + id + ":\n" + e.getMessage());
        }
    }

    /** Abre el ranking con los datos de los jugadores registrados. */
    private void verRanking() {
        List<Estadisticas> filas;
        try {
            filas = servidor.getSala().getRepositorio().ranking();
        } catch (ErrorBaseDatos e) {
            bbddCaida(e);
            Dialogo.avisar(this, "Ranking", "No se puede leer el ranking: la base de datos no responde.");
            return;
        }
        RankingDialog ranking = new RankingDialog(this);
        for (Estadisticas e : filas) {
            ranking.anadirFila(e.getNombre(), e.getPartidas(), e.getGanadas(), e.getElo());
        }
        ranking.setVisible(true);
    }

    /** MySQL ha fallado: pone el indicador en rojo y lo apunta en el registro (solo la primera vez). */
    private void bbddCaida(ErrorBaseDatos e) {
        if (bbddConectada) {
            setEstado(escuchando, false);
            LOG.error("Error de BBDD: {}", e.getDetalle());
            registrar("Error de BBDD: " + e.getDetalle());
        }
    }

    /** MySQL vuelve a responder después de un fallo: indicador en verde de nuevo. */
    private void bbddRecuperada() {
        if (!bbddConectada) {
            setEstado(escuchando, true);
            LOG.info("La base de datos vuelve a responder");
            registrar("La base de datos vuelve a responder");
        }
    }

    /** Pide confirmación, desconecta a todos los clientes y cierra el servidor. */
    private void detener() {
        if (Dialogo.confirmar(this, "Detener servidor",
                "¿Detener el servidor? Se desconectará a todos los jugadores.", "Detener", "Cancelar")) {
            if (web != null) {
                web.detener();
            }
            servidor.detener();
            dispose();
            System.exit(0);
        }
    }


    /** Para los tests: cuántas miniaturas de partidas hay. */
    int getNumeroMiniaturas() {
        return miniaturas.size();
    }

    /** Un tablero pequeño con una partida en directo y quién juega. */
    private static final class Miniatura extends JPanel {

        // Atributos
        private final BoardPanel tablero;
        private final JLabel titulo = Tema.texto("", Tema.PEQUENA);

        // Constructores
        private Miniatura(ResumenPartida r) {
            super(new BorderLayout(0, 4));
            setOpaque(false);
            tablero = new BoardPanel(r.getPosicion());
            tablero.setCoordenadas(false);
            tablero.setPreferredSize(new Dimension(LADO_MINIATURA, LADO_MINIATURA));
            titulo.setForeground(Tema.TEXTO_SUAVE);
            add(titulo, BorderLayout.NORTH);
            add(tablero, BorderLayout.CENTER);
        }

        // Metodos
        private void actualizar(ResumenPartida r) {
            tablero.setEstado(r.getPosicion());
            titulo.setText("Nº " + r.getId() + " · " + r.getNegras() + " – " + r.getBlancas()
                    + " · jugada " + r.getJugada());
        }
    }
}
