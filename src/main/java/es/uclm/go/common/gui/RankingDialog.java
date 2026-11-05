package es.uclm.go.common.gui;

import es.uclm.go.common.protocol.Protocol;

import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Window;
import java.awt.event.KeyEvent;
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
 * Ventana con el ranking de jugadores por porcentaje de victorias.
 * La usan el cliente (botón Ranking de la sala) y el servidor (botón Ver ranking).
 */
public final class RankingDialog extends JDialog {

    // Atributos
    private final DefaultTableModel modelo = new DefaultTableModel(
            new Object[] {"Pos.", "Jugador", "Partidas", "Ganadas", "% victorias"}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;
        }
    };
    private final JTable tabla = new JTable(modelo);

    // Constructores
    public RankingDialog(Window propietario) {
        super(propietario, "Ranking", Dialog.ModalityType.APPLICATION_MODAL);

        int[] anchos = {45, 140, 80, 80, 100};
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tabla.getColumnModel().getColumn(0).setMaxWidth(anchos[0]);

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
        raiz.add(Tema.texto("Ranking por % de victorias", Tema.TITULO), BorderLayout.NORTH);
        raiz.add(Tema.tabla(tabla), BorderLayout.CENTER);
        raiz.add(pie, BorderLayout.SOUTH);
        setContentPane(raiz);

        // La tecla Escape cierra el diálogo, esté donde esté el foco
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setSize(540, 360);
        setLocationRelativeTo(propietario);           // centrada sobre la ventana que la abre
    }

    // Metodos
    /** Vacía la tabla. */
    public void limpiar() {
        modelo.setRowCount(0);
    }

    /** Añade el siguiente jugador del ranking; la posición y el porcentaje se calculan aquí. */
    public void anadirFila(String jugador, int partidas, int ganadas) {
        int posicion = modelo.getRowCount() + 1;
        String porcentaje = partidas == 0 ? "-" : Math.round(100.0 * ganadas / partidas) + " %";
        modelo.addRow(new Object[] {posicion, jugador, partidas, ganadas, porcentaje});
    }
}