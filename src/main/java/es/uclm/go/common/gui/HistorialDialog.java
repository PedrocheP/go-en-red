package es.uclm.go.common.gui;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.PartidaHistorial.Resultado;
import es.uclm.go.common.protocol.Protocol;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana con las últimas partidas de un jugador y, debajo, la gráfica de su Elo.
 * Al elegir una (en la tabla o haciendo clic en su punto de la gráfica) y pulsar "Ver partida"
 * (o con doble clic o Intro) avisa al oyente con el número de la partida, y él decide
 * cómo conseguir la repetición: el servidor la lee de la BBDD y el cliente se la pide al servidor.
 * La usan el servidor (botón Ver historial) y el cliente (botón Mis partidas).
 */
public final class HistorialDialog extends JDialog {

    // Constantes
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int ICONO = 14;
    private static final int COLUMNA_COLOR = 2;
    private static final int COLUMNA_RESULTADO = 3;
    private static final int COLUMNA_ELO = 4;

    // Atributos
    private final List<PartidaHistorial> partidas;
    private final DefaultTableModel modelo = new DefaultTableModel(
            new Object[] {"Fecha", "Rival", "Color", "Resultado", "Elo", "Motivo", "Puntuación", "Tablero",
                          "Movs."}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;
        }
    };
    private final JTable tabla = new JTable(modelo);
    private final JButton btnVer = Tema.boton("Ver partida", Tema.BOTON_VERDE);
    private final GraficaElo grafica;
    private IntConsumer verPartida = id -> { };   // por defecto no hace nada

    // Constructores
    /**
     * @param propietario la ventana sobre la que se abre
     * @param jugador     de quién es el historial
     * @param partidas    sus partidas, de la más reciente a la más antigua
     */
    public HistorialDialog(Window propietario, String jugador, List<PartidaHistorial> partidas) {
        super(propietario, "Historial de " + jugador, Dialog.ModalityType.APPLICATION_MODAL);
        this.partidas = List.copyOf(partidas);
        for (PartidaHistorial p : this.partidas) {
            modelo.addRow(fila(p));
        }

        prepararTabla();
        grafica = new GraficaElo(this.partidas);
        grafica.setAlElegir(this::seleccionar);
        Tarjeta tarjetaGrafica = new Tarjeta();
        tarjetaGrafica.setLayout(new BorderLayout(0, 8));
        tarjetaGrafica.add(Tema.encabezado("Evolución del Elo"), BorderLayout.NORTH);
        tarjetaGrafica.add(grafica, BorderLayout.CENTER);
        JPanel centro = new JPanel(new BorderLayout(0, 12));
        centro.setOpaque(false);
        centro.add(Tema.tabla(tabla), BorderLayout.CENTER);
        centro.add(tarjetaGrafica, BorderLayout.SOUTH);
        btnVer.addActionListener(e -> verSeleccionada());
        JButton btnCerrar = Tema.boton("Cerrar", Tema.BOTON);
        btnCerrar.addActionListener(e -> dispose());
        actualizarBotonVer();

        JLabel nota = Tema.texto(this.partidas.isEmpty() ? ""
                        : "Doble clic en una partida (o clic en su punto de la gráfica y Ver partida)"
                                + " para verla de nuevo.",
                Tema.NORMAL.deriveFont(12f));
        nota.setForeground(Tema.TEXTO_SUAVE);
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setOpaque(false);
        botones.add(btnVer);
        botones.add(btnCerrar);
        JPanel pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        pie.add(nota, BorderLayout.WEST);
        pie.add(botones, BorderLayout.EAST);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(16, 16, 16, 16));
        raiz.add(crearCabecera(jugador), BorderLayout.NORTH);
        raiz.add(centro, BorderLayout.CENTER);
        raiz.add(pie, BorderLayout.SOUTH);
        setContentPane(raiz);

        // Escape cierra e Intro abre la partida elegida, esté donde esté el foco
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(e -> verSeleccionada(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setSize(960, 680);
        setLocationRelativeTo(propietario);
    }

    // Metodos
    /** Quién se entera cuando se pide ver una partida (recibe su número). */
    public void setVerPartida(IntConsumer verPartida) {
        this.verPartida = verPartida;
    }

    /** Los datos de una fila de la tabla. */
    private static Object[] fila(PartidaHistorial p) {
        return new Object[] {FECHA.format(p.getFecha()), Textos.nombre(p.getRival()), p.getMiColor(),
                p.getResultado(), p, Textos.motivo(p.getMotivo()),
                p.getPuntos().map(Textos::puntos).orElse("—"),
                p.getTamano() + "x" + p.getTamano(), p.getMovimientos()};
    }

    /** Título con el nombre y debajo el resumen: cuántas ganadas, perdidas y empatadas. */
    private JPanel crearCabecera(String jugador) {
        int ganadas = 0;
        int perdidas = 0;
        int empatadas = 0;
        for (PartidaHistorial p : partidas) {
            switch (p.getResultado()) {
                case GANADA -> ganadas++;
                case PERDIDA -> perdidas++;
                case EMPATADA -> empatadas++;
            }
        }
        String resumen;
        if (partidas.isEmpty()) {
            resumen = "Todavía no hay partidas terminadas.";
        } else {
            resumen = cantidad(partidas.size(), "partida") + "  ·  " + cantidad(ganadas, "ganada") + "  ·  "
                    + cantidad(perdidas, "perdida") + "  ·  " + cantidad(empatadas, "empatada");
            if (partidas.size() >= Protocol.MAXIMO_HISTORIAL) {
                resumen += "  (las " + Protocol.MAXIMO_HISTORIAL + " más recientes)";
            }
        }
        JLabel lblResumen = Tema.texto(resumen, Tema.NORMAL);
        lblResumen.setForeground(Tema.TEXTO_SUAVE);

        JPanel cabecera = new JPanel();
        cabecera.setLayout(new BoxLayout(cabecera, BoxLayout.Y_AXIS));
        cabecera.setOpaque(false);
        cabecera.add(Tema.texto("Historial de " + jugador, Tema.TITULO));
        cabecera.add(lblResumen);
        return cabecera;
    }

    /** @return "1 ganada" o "3 ganadas": el número con la palabra en singular o en plural */
    private static String cantidad(int n, String palabra) {
        return n + " " + (n == 1 ? palabra : palabra + "s");
    }

    /** Anchos, selección de una sola fila, colores de las columnas y el doble clic. */
    private void prepararTabla() {
        int[] anchos = {125, 110, 85, 80, 95, 95, 110, 60, 50};
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.getColumnModel().getColumn(COLUMNA_COLOR).setCellRenderer(new CeldaColor());
        tabla.getColumnModel().getColumn(COLUMNA_RESULTADO).setCellRenderer(new CeldaResultado());
        tabla.getColumnModel().getColumn(COLUMNA_ELO).setCellRenderer(new CeldaElo());
        tabla.getSelectionModel().addListSelectionListener(e -> actualizarBotonVer());
        tabla.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && tabla.rowAtPoint(e.getPoint()) >= 0) {
                    verSeleccionada();
                }
            }
        });
    }

    /** "Ver partida" solo se puede pulsar con una fila elegida. */
    private void actualizarBotonVer() {
        boolean hayFila = tabla.getSelectedRow() >= 0;
        btnVer.setEnabled(hayFila);
        btnVer.setBackground(hayFila ? Tema.BOTON_VERDE : Tema.BOTON_APAGADO);
    }

    /** Selecciona en la tabla la partida con ese número y la hace visible (clic en la gráfica). */
    private void seleccionar(int id) {
        for (int fila = 0; fila < partidas.size(); fila++) {
            if (partidas.get(fila).getId() == id) {
                int vista = tabla.convertRowIndexToView(fila);
                tabla.setRowSelectionInterval(vista, vista);
                tabla.scrollRectToVisible(tabla.getCellRect(vista, 0, true));
                return;
            }
        }
    }

    /** Avisa al oyente con el número de la partida elegida. */
    private void verSeleccionada() {
        int fila = tabla.getSelectedRow();
        if (fila >= 0) {
            verPartida.accept(partidas.get(tabla.convertRowIndexToModel(fila)).getId());
        }
    }

    // Getters
    /** @return la tabla (para los tests) */
    JTable getTabla() {
        return tabla;
    }

    /** @return el botón Ver partida (para los tests) */
    JButton getBotonVer() {
        return btnVer;
    }

    /** @return la gráfica del Elo (para los tests) */
    GraficaElo getGrafica() {
        return grafica;
    }

    // Clases auxiliares
    /** Celda de la columna Color: piedra pequeña y "Negras" o "Blancas". */
    private static final class CeldaColor extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean elegida,
                                                       boolean foco, int fila, int columna) {
            Piedra color = (Piedra) valor;
            super.getTableCellRendererComponent(tabla, Textos.color(color), elegida, false, fila, columna);
            setIcon(new IconoPiedra(color, ICONO));
            setIconTextGap(6);
            return this;
        }
    }

    /** Celda de la columna Resultado: "Ganada" en verde, "Perdida" en rojo y "Empate" en claro. */
    private static final class CeldaResultado extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean elegida,
                                                       boolean foco, int fila, int columna) {
            Resultado resultado = (Resultado) valor;
            super.getTableCellRendererComponent(tabla, Textos.resultado(resultado), elegida, false, fila, columna);
            Color color = switch (resultado) {
                case GANADA -> Tema.OK;
                case PERDIDA -> Tema.ERROR;
                case EMPATADA -> Tema.TEXTO;
            };
            setForeground(color);
            setFont(getFont().deriveFont(Font.BOLD));
            return this;
        }
    }

    /** Celda de la columna Elo: "1216 (+16)" en verde si sube, en rojo si baja; "—" si no se calculó. */
    private static final class CeldaElo extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable tabla, Object valor, boolean elegida,
                                                       boolean foco, int fila, int columna) {
            PartidaHistorial p = (PartidaHistorial) valor;
            super.getTableCellRendererComponent(tabla, Textos.elo(p), elegida, false, fila, columna);
            int cambio = p.getCambioElo().orElse(0);
            if (cambio > 0) {
                setForeground(Tema.OK);
            } else if (cambio < 0) {
                setForeground(Tema.ERROR);
            } else {
                setForeground(Tema.TEXTO);
            }
            return this;
        }
    }
}
