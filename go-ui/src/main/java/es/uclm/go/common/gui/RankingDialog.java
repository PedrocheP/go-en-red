package es.uclm.go.common.gui;

import es.uclm.go.common.protocol.Protocol;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

/**
 * Ventana con el ranking de jugadores, en dos listas: por porcentaje de victorias (la que se
 * abre primero) y por Elo. Dos botones arriba cambian de una a otra.
 * La usan el cliente (botón Ranking de la sala) y el servidor (botón Ver ranking).
 */
public final class RankingDialog extends JDialog {

    /** Un jugador del ranking. */
    private static final class Fila {
        private final String jugador;
        private final int partidas;
        private final int ganadas;
        private final int elo;

        private Fila(String jugador, int partidas, int ganadas, int elo) {
            this.jugador = jugador;
            this.partidas = partidas;
            this.ganadas = ganadas;
            this.elo = elo;
        }
    }

    // Constantes
    private static final String LISTA_VICTORIAS = "victorias";
    private static final String LISTA_ELO = "elo";

    // Atributos
    private final DefaultTableModel modeloVictorias = modelo("Pos.", "Jugador", "Partidas", "Ganadas", "% victorias");
    private final DefaultTableModel modeloElo = modelo("Pos.", "Jugador", "Elo", "Partidas", "% victorias");
    /** Los jugadores en el orden en que se han añadido (por % de victorias). */
    private final List<Fila> filas = new ArrayList<>();
    private final CardLayout listas = new CardLayout();
    private final JPanel centro = new JPanel(listas);
    private final JLabel titulo = Tema.texto("", Tema.TITULO);
    private final JButton btnVictorias = Tema.boton("Por % de victorias", Tema.BOTON);
    private final JButton btnElo = Tema.boton("Por Elo", Tema.BOTON);
    private boolean porElo;

    // Constructores
    public RankingDialog(Window propietario) {
        super(propietario, "Ranking", Dialog.ModalityType.APPLICATION_MODAL);

        centro.setOpaque(false);
        centro.add(Tema.tabla(tabla(modeloVictorias)), LISTA_VICTORIAS);
        centro.add(Tema.tabla(tabla(modeloElo)), LISTA_ELO);

        btnVictorias.addActionListener(e -> mostrar(false));
        btnElo.addActionListener(e -> mostrar(true));
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setOpaque(false);
        botones.add(btnVictorias);
        botones.add(btnElo);
        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        cabecera.add(titulo, BorderLayout.WEST);
        cabecera.add(botones, BorderLayout.EAST);

        JLabel nota = Tema.texto("Solo aparecen jugadores con " + Protocol.MINIMO_PARTIDAS_RANKING + " partidas o más.",
                Tema.NORMAL.deriveFont(12f));
        JButton btnCerrar = Tema.boton("Cerrar", Tema.BOTON);
        btnCerrar.addActionListener(e -> dispose());

        JPanel pie = new JPanel(new BorderLayout());
        pie.setOpaque(false);
        pie.add(nota, BorderLayout.WEST);
        pie.add(btnCerrar, BorderLayout.EAST);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(16, 16, 16, 16));
        raiz.add(cabecera, BorderLayout.NORTH);
        raiz.add(centro, BorderLayout.CENTER);
        raiz.add(pie, BorderLayout.SOUTH);
        setContentPane(raiz);
        mostrar(false);

        // La tecla Escape cierra el diálogo, esté donde esté el foco
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setSize(640, 380);
        setLocationRelativeTo(propietario);           // centrada sobre la ventana que la abre
    }

    // Metodos
    /** Un modelo de tabla que solo se mira, con esas columnas. */
    private static DefaultTableModel modelo(Object... columnas) {
        return new DefaultTableModel(columnas, 0) {
            @Override
            public boolean isCellEditable(int fila, int columna) {
                return false;
            }
        };
    }

    /** Una tabla para el modelo, con los anchos de las cinco columnas. */
    private static JTable tabla(DefaultTableModel modelo) {
        JTable tabla = new JTable(modelo);
        int[] anchos = {45, 160, 80, 80, 100};
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tabla.getColumnModel().getColumn(0).setMaxWidth(anchos[0]);
        return tabla;
    }

    /** Enseña una de las dos listas y apaga el botón de la que ya se está viendo. */
    private void mostrar(boolean porElo) {
        this.porElo = porElo;
        listas.show(centro, porElo ? LISTA_ELO : LISTA_VICTORIAS);
        titulo.setText(porElo ? "Ranking por Elo" : "Ranking por % de victorias");
        btnVictorias.setEnabled(porElo);
        btnVictorias.setBackground(porElo ? Tema.BOTON : Tema.BOTON_APAGADO);
        btnElo.setEnabled(!porElo);
        btnElo.setBackground(porElo ? Tema.BOTON_APAGADO : Tema.BOTON);
    }

    /** Vacía las dos listas. */
    public void limpiar() {
        filas.clear();
        modeloVictorias.setRowCount(0);
        modeloElo.setRowCount(0);
    }

    /**
     * Añade el siguiente jugador del ranking por % de victorias; la posición y el porcentaje se
     * calculan aquí. La lista por Elo se reordena sola: de mayor a menor Elo y, a igual Elo,
     * por orden alfabético.
     *
     * @param jugador  el nombre
     * @param partidas las partidas jugadas
     * @param ganadas  las ganadas
     * @param elo      su Elo
     */
    public void anadirFila(String jugador, int partidas, int ganadas, int elo) {
        Fila nueva = new Fila(jugador, partidas, ganadas, elo);
        filas.add(nueva);
        modeloVictorias.addRow(new Object[] {filas.size(), jugador, partidas, ganadas, porcentaje(nueva)});

        List<Fila> porElo = new ArrayList<>(filas);
        porElo.sort(Comparator.comparingInt((Fila f) -> -f.elo).thenComparing(f -> f.jugador.toLowerCase()));
        modeloElo.setRowCount(0);
        for (Fila f : porElo) {
            modeloElo.addRow(new Object[] {modeloElo.getRowCount() + 1, f.jugador, f.elo, f.partidas, porcentaje(f)});
        }
    }

    private static String porcentaje(Fila f) {
        return f.partidas == 0 ? "-" : Math.round(100.0 * f.ganadas / f.partidas) + " %";
    }

    // Getters
    /** @return true si se está viendo la lista por Elo; false si la de % de victorias */
    public boolean isPorElo() {
        return porElo;
    }

    /** Para los tests: los nombres de la lista por % de victorias, en orden. */
    List<String> getJugadoresPorVictorias() {
        return columnaDeNombres(modeloVictorias);
    }

    /** Para los tests: los nombres de la lista por Elo, en orden. */
    List<String> getJugadoresPorElo() {
        return columnaDeNombres(modeloElo);
    }

    /** Para los tests: pulsa el botón "Por Elo". */
    void verPorElo() {
        btnElo.doClick();
    }

    private static List<String> columnaDeNombres(DefaultTableModel modelo) {
        List<String> nombres = new ArrayList<>();
        for (int i = 0; i < modelo.getRowCount(); i++) {
            nombres.add((String) modelo.getValueAt(i, 1));
        }
        return nombres;
    }
}
