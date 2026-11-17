package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.Piedra;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.Optional;
import java.util.Random;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * Diálogo para empezar una partida contra la IA en este ordenador: tablero, color y nivel.
 * Es modal, con el mismo estilo que Dialogo. Hay que usarlo desde el hilo de Swing.
 */
public final class PartidaIADialog extends JDialog {

    // Constantes
    private static final int[] TAMANOS = {9, 13, 19};
    private static final int ICONO = 28;

    // Atributos
    private final JComboBox<String> cmbTablero =
            Tema.combo(new JComboBox<>(new String[] {"9 x 9", "13 x 13", "19 x 19"}));
    private final JComboBox<String> cmbColor =
            Tema.combo(new JComboBox<>(new String[] {"Al azar", "Negras", "Blancas"}));
    private final JComboBox<NivelIA> cmbNivel = Tema.combo(new JComboBox<>(NivelIA.values()));
    private boolean aceptado;

    // Constructores
    PartidaIADialog(Window padre) {
        super(padre, "Jugar contra la IA", Dialog.ModalityType.APPLICATION_MODAL);
        cmbNivel.setSelectedItem(NivelIA.NORMAL);

        JLabel titulo = Tema.texto("Jugar contra la IA", Tema.TITULO.deriveFont(17f));
        titulo.setIcon(new IconoPiedra(Piedra.NEGRA, ICONO));
        titulo.setIconTextGap(12);
        JLabel nota = Tema.texto("<html><div style='width:250px'>En este ordenador, sin servidor. "
                + "La partida no se guarda en la base de datos.</div></html>", Tema.NORMAL.deriveFont(12f));
        nota.setForeground(Tema.TEXTO_SUAVE);

        JPanel campos = new JPanel(new GridLayout(0, 2, 12, 10));
        campos.setOpaque(false);
        campos.add(etiqueta("Tablero"));
        campos.add(cmbTablero);
        campos.add(etiqueta("Juegas con"));
        campos.add(cmbColor);
        campos.add(etiqueta("Nivel de la IA"));
        campos.add(cmbNivel);

        JPanel centro = new JPanel(new BorderLayout(0, 12));
        centro.setOpaque(false);
        centro.add(campos, BorderLayout.CENTER);
        centro.add(nota, BorderLayout.SOUTH);

        JButton btnEmpezar = Tema.boton("Empezar", Tema.BOTON_VERDE);
        JButton btnCancelar = Tema.boton("Cancelar", Tema.BOTON);
        btnEmpezar.addActionListener(e -> cerrar(true));
        btnCancelar.addActionListener(e -> cerrar(false));
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setOpaque(false);
        botones.add(btnCancelar);
        botones.add(btnEmpezar);

        JPanel raiz = new JPanel(new BorderLayout(0, 16));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Tema.BORDE), new EmptyBorder(18, 20, 16, 20)));
        raiz.add(titulo, BorderLayout.NORTH);
        raiz.add(centro, BorderLayout.CENTER);
        raiz.add(botones, BorderLayout.SOUTH);
        setContentPane(raiz);

        getRootPane().setDefaultButton(btnEmpezar);   // Intro empieza
        getRootPane().registerKeyboardAction(e -> cerrar(false),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);   // la X equivale a cancelar
        setResizable(false);
        pack();
        setMinimumSize(new Dimension(380, getHeight()));
        setLocationRelativeTo(padre);
    }

    // Metodos
    /**
     * Muestra el diálogo y espera a que se cierre.
     *
     * @param padre componente de la ventana sobre la que se muestra
     * @return las opciones elegidas, o vacío si se ha cancelado
     */
    public static Optional<Opciones> pedir(Component padre) {
        Window ventana = padre == null || padre instanceof Window
                ? (Window) padre : SwingUtilities.getWindowAncestor(padre);
        PartidaIADialog d = new PartidaIADialog(ventana);
        d.setVisible(true);   // modal: se queda aquí hasta que se cierra
        return d.aceptado ? Optional.of(d.getOpciones(new Random())) : Optional.empty();
    }

    /** Las opciones elegidas; "Al azar" se sortea con ese generador. */
    Opciones getOpciones(Random azar) {
        Piedra jugador = switch (cmbColor.getSelectedIndex()) {
            case 1 -> Piedra.NEGRA;
            case 2 -> Piedra.BLANCA;
            default -> azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA;
        };
        return new Opciones(TAMANOS[cmbTablero.getSelectedIndex()], jugador, (NivelIA) cmbNivel.getSelectedItem());
    }

    private void cerrar(boolean respuesta) {
        aceptado = respuesta;
        dispose();
    }

    private static JLabel etiqueta(String texto) {
        JLabel l = Tema.texto(texto, Tema.NORMAL);
        l.setForeground(Tema.TEXTO_SUAVE);
        return l;
    }

    // Clases auxiliares
    /** Lo elegido en el diálogo. */
    public static final class Opciones {

        // Atributos
        private final int tamano;
        private final Piedra colorJugador;
        private final NivelIA nivel;

        // Constructores
        Opciones(int tamano, Piedra colorJugador, NivelIA nivel) {
            this.tamano = tamano;
            this.colorJugador = colorJugador;
            this.nivel = nivel;
        }

        // Getters
        public int getTamano() {
            return tamano;
        }

        /** @return con qué color juega la persona (la IA lleva el otro) */
        public Piedra getColorJugador() {
            return colorJugador;
        }

        public NivelIA getNivel() {
            return nivel;
        }
    }
}
