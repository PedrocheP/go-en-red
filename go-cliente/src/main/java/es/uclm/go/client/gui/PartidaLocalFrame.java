package es.uclm.go.client.gui;

import es.uclm.go.common.ia.Analisis;
import es.uclm.go.client.NivelIA;
import es.uclm.go.common.gui.IconoPrograma;
import es.uclm.go.common.gui.Analista;
import es.uclm.go.common.gui.BarraProbabilidad;
import es.uclm.go.common.gui.BoardPanel;
import es.uclm.go.common.gui.Dialogo;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.gui.Sonidos;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.model.ScoreCalculator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * Partida de Go en un solo ordenador, sin servidor: entre dos personas (la demo de la
 * Práctica 3) o contra la IA. Las reglas las aplica GoRules; esta ventana solo recoge las
 * acciones y muestra el resultado. No se guarda en la base de datos (eso lo hace el servidor).
 * <p>
 * Contra la IA: cuando le toca, piensa en otro hilo (JugadorAutomatico) y su jugada se aplica
 * aquí con GoRules. En el recuento propone las piedras muertas (de los dos colores); el jugador
 * puede cambiarlas con clic antes de aceptar, o reanudar la partida.
 */
public final class PartidaLocalFrame extends JFrame {

    // Constantes
    private static final int TAMANO = 9;
    private static final double KOMI = 7.5;
    private static final int ANCHO_LATERAL = 240;
    private static final int ICONO = 18;
    /** Cuánto piensa la IA para la barra de probabilidad, la pista y el territorio estimado. */
    private static final long TIEMPO_ANALISIS_MS = 700;

    // Atributos
    private final GameState estado;
    private final BoardPanel tablero;
    private final Set<Point> muertas = new HashSet<>();   // piedras marcadas en el recuento
    private String resultado = "";                        // detalle del final ("Por abandono" o los puntos)
    /** Con qué color juega la IA; VACIA si juegan dos personas. */
    private final Piedra colorIA;
    private final JugadorAutomatico ia;
    private boolean muertasPropuestas;                    // la IA ya propuso las muertas en este recuento

    private final JLabel lblTurnoTitulo = Tema.encabezado("");
    private final JLabel lblTurno = Tema.texto("", Tema.TITULO);
    private final JLabel lblCapNegras = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblCapBlancas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblPuntosTitulo = Tema.encabezado("");
    private final JLabel lblPuntos = Tema.texto("", Tema.NORMAL);
    private final JLabel lblMensaje = Tema.texto("", Tema.NORMAL);
    private final JButton btnPasar = Tema.boton("Pasar", Tema.BOTON);
    private final JButton btnAbandonar = Tema.boton("Abandonar", Tema.BOTON_ROJO);
    private final JButton btnAceptar = Tema.boton("Aceptar recuento", Tema.BOTON_VERDE);
    private final JButton btnReanudar = Tema.boton("Reanudar partida", Tema.BOTON);
    private final JButton btnPista = Tema.boton("Pista", Tema.BOTON);
    private final javax.swing.JCheckBox chkTerritorio = Tema.casilla(new javax.swing.JCheckBox("Territorio estimado"));
    private final javax.swing.JCheckBox chkSonido = Tema.casilla(new javax.swing.JCheckBox("Sonido"));
    private final javax.swing.JCheckBox chkCoordenadas = Tema.casilla(new javax.swing.JCheckBox("Coordenadas"));
    private final BarraProbabilidad barra = new BarraProbabilidad();
    private final Analista analista = new Analista(TIEMPO_ANALISIS_MS);
    private Analisis analisis;          // el último que ha llegado (puede ser de una posición anterior)
    private int jugadaEnAnalisis = -1;  // número de jugada que se está analizando ahora (-1 = ninguna)
    private boolean pistaPedida;        // se ha pulsado Pista y aún no ha llegado el análisis

    // Constructores
    /** Partida entre dos personas en el mismo ordenador. */
    public PartidaLocalFrame(int tamano, double komi) {
        this(tamano, komi, Piedra.VACIA, NivelIA.NORMAL, JugadorAutomatico.PAUSA_MS);
    }

    /**
     * Partida contra la IA.
     *
     * @param colorIA con qué color juega la IA (NEGRA o BLANCA)
     * @param nivel   el nivel de la IA
     */
    public PartidaLocalFrame(int tamano, double komi, Piedra colorIA, NivelIA nivel) {
        this(tamano, komi, colorIA, nivel, JugadorAutomatico.PAUSA_MS);
    }

    /**
     * @param colorIA con qué color juega la IA, o VACIA si juegan dos personas
     * @param nivel   el nivel de la IA (no se usa si no hay IA)
     * @param pausaMs pausa mínima por jugada de la IA (JugadorAutomatico.PAUSA_MS; 0 en los tests)
     */
    PartidaLocalFrame(int tamano, double komi, Piedra colorIA, NivelIA nivel, long pausaMs) {
        super(colorIA == Piedra.VACIA ? "Go - partida local" : "Go - contra la IA (" + nivel + ")");
        IconoPrograma.ponerEn(this);
        this.colorIA = colorIA;
        this.ia = new JugadorAutomatico(nivel, pausaMs, this::falloDeLaIA);
        estado = new GameState(tamano, komi);
        tablero = new BoardPanel(estado);
        tablero.setListener(this::alPulsar);

        btnPasar.addActionListener(e -> pasar());
        btnAbandonar.addActionListener(e -> abandonar());
        btnAceptar.addActionListener(e -> aceptarRecuento());
        btnReanudar.addActionListener(e -> reanudar());
        btnPista.addActionListener(e -> pedirPista());
        chkTerritorio.setSelected(Preferencias.get().isTerritorio());
        chkTerritorio.addActionListener(e -> {
            Preferencias.get().setTerritorio(chkTerritorio.isSelected());
            mostrarAnalisis();
        });
        chkSonido.setSelected(Preferencias.get().isSonido());
        chkSonido.addActionListener(e -> Preferencias.get().setSonido(chkSonido.isSelected()));
        chkCoordenadas.setSelected(Preferencias.get().isCoordenadas());
        chkCoordenadas.addActionListener(e -> {
            Preferencias.get().setCoordenadas(chkCoordenadas.isSelected());
            tablero.setCoordenadas(chkCoordenadas.isSelected());
        });
        btnPista.setToolTipText("La IA marca en verde la jugada que haría ella");

        setLayout(new BorderLayout());
        add(tablero, BorderLayout.CENTER);
        add(crearLateral(), BorderLayout.EAST);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);   // cerrar la partida no cierra la sala
        pack();
        setMinimumSize(new Dimension(600, 450));
        setLocationRelativeTo(null);   // centrada en la pantalla
        if (hayIA()) {
            mensaje("Juegas con " + nombre(colorIA.opuesta()).toLowerCase() + " contra la IA ("
                    + nivel + "). Empiezan las negras.");
        } else {
            mensaje("Empiezan las negras. Haz clic en una intersección para jugar.");
        }
        actualizarVista();
        comprobarIA();   // si la IA lleva negras, empieza ella
    }

    // Metodos
    /** Punto de entrada: abre la ventana en el hilo de Swing. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            PartidaLocalFrame ventana = new PartidaLocalFrame(TAMANO, KOMI);
            ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);   // lanzada sola: al cerrarla, termina el programa
            ventana.setVisible(true);
        });
    }

    /** Columna derecha: tarjetas con la información de la partida y botones abajo. */
    private JPanel crearLateral() {
        JPanel lateral = new JPanel();
        lateral.setLayout(new BoxLayout(lateral, BoxLayout.Y_AXIS));
        lateral.setBackground(Tema.FONDO);
        lateral.setBorder(new EmptyBorder(16, 4, 16, 16));
        lateral.setPreferredSize(new Dimension(ANCHO_LATERAL, 0));
        lblMensaje.setForeground(Tema.TEXTO_SUAVE);

        Tarjeta turno = new Tarjeta();
        turno.add(lblTurnoTitulo);
        turno.add(Box.createVerticalStrut(6));
        turno.add(lblTurno);

        Tarjeta capturas = new Tarjeta();
        capturas.add(Tema.encabezado("Capturas"));
        capturas.add(Box.createVerticalStrut(6));
        capturas.add(filaCapturas(Piedra.NEGRA, lblCapNegras));
        capturas.add(Box.createVerticalStrut(4));
        capturas.add(filaCapturas(Piedra.BLANCA, lblCapBlancas));

        Tarjeta puntos = new Tarjeta();
        puntos.add(lblPuntosTitulo);
        puntos.add(Box.createVerticalStrut(6));
        puntos.add(lblPuntos);

        Tarjeta probabilidad = new Tarjeta();
        probabilidad.add(Tema.encabezado("Quién va ganando"));
        probabilidad.add(Box.createVerticalStrut(6));
        barra.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        probabilidad.add(barra);
        probabilidad.add(Box.createVerticalStrut(6));
        chkTerritorio.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        probabilidad.add(chkTerritorio);
        JPanel opciones = new JPanel(new java.awt.GridLayout(1, 2));
        opciones.setOpaque(false);
        opciones.add(chkSonido);
        opciones.add(chkCoordenadas);
        opciones.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        probabilidad.add(opciones);

        JComponent[] componentes = {
                turno, capturas, puntos, probabilidad, lblMensaje, btnPista, btnPasar, btnAbandonar, btnAceptar,
                btnReanudar
        };
        for (JComponent c : componentes) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);   // todo alineado a la izquierda
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        }
        lblMensaje.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));

        lateral.add(turno);
        lateral.add(Box.createVerticalStrut(10));
        lateral.add(capturas);
        lateral.add(Box.createVerticalStrut(10));
        lateral.add(puntos);
        lateral.add(Box.createVerticalStrut(10));
        lateral.add(probabilidad);
        lateral.add(Box.createVerticalStrut(14));
        lateral.add(lblMensaje);
        lateral.add(Box.createVerticalGlue());   // empuja los botones hacia abajo
        lateral.add(btnPista);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(btnPasar);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(btnAbandonar);
        lateral.add(Box.createVerticalStrut(20));
        lateral.add(btnAceptar);
        lateral.add(Box.createVerticalStrut(8));
        lateral.add(btnReanudar);
        return lateral;
    }

    /** Fila "piedra Negras ........ 3" de la tarjeta de capturas. */
    private static JPanel filaCapturas(Piedra color, JLabel numero) {
        JLabel nombre = Tema.texto(nombre(color), Tema.NORMAL);
        nombre.setIcon(new IconoPiedra(color, ICONO));
        nombre.setIconTextGap(8);
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.add(nombre, BorderLayout.WEST);
        fila.add(numero, BorderLayout.EAST);
        fila.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        return fila;
    }

    /** Al cerrar la ventana, la IA deja de pensar. */
    @Override
    public void dispose() {
        ia.cancelar();
        analista.cancelar();
        super.dispose();
    }

    /** Clic en el tablero: jugar durante la partida, marcar grupos durante el recuento. */
    private void alPulsar(Point p) {
        if (ia.isPensando()) {
            mensaje(estado.getFase() == Fase.RECUENTO ? "La IA está buscando los grupos muertos…"
                    : "Le toca a la IA: espera a que juegue.");
            return;
        }
        switch (estado.getFase()) {
            case JUGANDO -> jugar(p);
            case RECUENTO -> marcarGrupo(p);
            case TERMINADA -> { }   // la partida ha acabado: los clics no hacen nada
        }
    }

    private void jugar(Point p) {
        Piedra quien = estado.getTurno();
        ResultadoJugada r = GoRules.jugar(estado, quien, p);
        if (r.esValida()) {
            Sonidos.sonar(r.getCapturadas().isEmpty() ? Sonidos.Efecto.PIEDRA : Sonidos.Efecto.CAPTURA);
        }
        if (!r.esValida()) {
            mensaje(Mensajes.motivo(r.getTipo()));
        } else if (!r.getCapturadas().isEmpty()) {
            mensaje(nombre(quien) + " capturan " + r.getCapturadas().size() + " piedra(s).");
        } else {
            mensaje("");
        }
        actualizarVista();
        comprobarIA();
    }

    private void pasar() {
        Piedra quien = estado.getTurno();
        ResultadoJugada r = GoRules.pasar(estado, quien);
        if (r.esValida()) {
            Sonidos.sonar(Sonidos.Efecto.PASE);
        }
        if (!r.esValida()) {
            mensaje(Mensajes.motivo(r.getTipo()));
        } else if (estado.getFase() == Fase.RECUENTO) {
            empezarRecuento();
        } else {
            mensaje(nombre(quien) + " pasan.");
        }
        actualizarVista();
        comprobarIA();
    }

    /** Dos pases seguidos: se marcan las muertas (contra la IA, las propone ella). */
    private void empezarRecuento() {
        muertas.clear();
        muertasPropuestas = false;
        if (hayIA()) {
            mensaje("Dos pases seguidos: la IA está buscando los grupos muertos…");
        } else {
            mensaje("Dos pases seguidos. Haced clic en los grupos muertos para marcarlos "
                    + "y pulsad «Aceptar recuento». Si no estáis de acuerdo, «Reanudar partida».");
        }
    }

    /**
     * Si le toca a la IA, la pone a pensar; en el recuento, le pide las muertas (una vez).
     * Al terminar la partida, la para.
     */
    private void comprobarIA() {
        if (!hayIA() || ia.isPensando()) {
            return;
        }
        switch (estado.getFase()) {
            case JUGANDO -> {
                if (estado.getTurno() == colorIA) {
                    int numero = estado.getNumeroJugada();
                    ia.pensar(estado.copiar(), jugada -> jugarComoIA(numero, jugada));
                    actualizarVista();   // "la IA está pensando" y botones apagados
                }
            }
            case RECUENTO -> {
                if (!muertasPropuestas) {
                    ia.estimarMuertas(estado.copiar(), this::proponerMuertas);
                    actualizarVista();
                }
            }
            case TERMINADA -> ia.cancelar();
        }
    }

    /** La IA ha decidido: aplica su jugada (o su pase) si la partida sigue igual que cuando empezó a pensar. */
    private void jugarComoIA(int numero, Optional<Point> jugada) {
        if (estado.getFase() != Fase.JUGANDO || estado.getTurno() != colorIA || estado.getNumeroJugada() != numero) {
            return;
        }
        boolean haJugado = false;
        if (jugada.isPresent()) {
            ResultadoJugada r = GoRules.jugar(estado, colorIA, jugada.get());
            if (r.esValida()) {
                haJugado = true;
                int capturadas = r.getCapturadas().size();
                Sonidos.sonar(capturadas == 0 ? Sonidos.Efecto.PIEDRA : Sonidos.Efecto.CAPTURA);
                mensaje("La IA (" + nombre(colorIA).toLowerCase() + ") juega en "
                        + BoardPanel.nombreCasilla(jugada.get(), estado.getTablero().getTamano())
                        + (capturadas == 0 ? "." : " y captura " + capturadas + " piedra(s)."));
            }
        }
        if (!haJugado) {
            GoRules.pasar(estado, colorIA);
            Sonidos.sonar(Sonidos.Efecto.PASE);   // pasa (o, si propusiera algo no válido, que no debería, también)
            if (estado.getFase() == Fase.RECUENTO) {
                empezarRecuento();
            } else {
                mensaje("La IA pasa. Si crees que la partida ha terminado, pasa tú también.");
            }
        }
        actualizarVista();
        comprobarIA();
    }

    /** La IA ha estimado las muertas: se marcan en el tablero y el jugador puede cambiarlas. */
    private void proponerMuertas(Set<Point> estimadas) {
        if (estado.getFase() != Fase.RECUENTO || muertasPropuestas) {
            return;
        }
        muertasPropuestas = true;
        muertas.clear();
        muertas.addAll(estimadas);
        mensaje((estimadas.isEmpty() ? "La IA no ve piedras muertas." : "La IA marca las piedras que cree muertas.")
                + " Haz clic en un grupo para cambiarlo y pulsa «Aceptar recuento», o «Reanudar partida».");
        actualizarVista();
    }

    /** La IA ha fallado: la partida sigue, pero no se puede seguir jugando contra ella. */
    private void falloDeLaIA(String texto) {
        mensaje(texto);
        actualizarVista();
    }

    /**
     * Abandona, después de pedir confirmación: contra la IA, el jugador; entre dos personas,
     * quien tiene el turno.
     */
    private void abandonar() {
        Piedra quien = hayIA() ? colorIA.opuesta() : estado.getTurno();
        String pregunta = hayIA() ? "¿Seguro que quieres abandonar? Ganará la IA."
                : "¿Seguro que las " + nombre(quien).toLowerCase() + " abandonan?";
        if (!Dialogo.confirmar(this, "Abandonar", pregunta, "Abandonar", "Seguir jugando")) {
            return;
        }
        ia.cancelar();
        ResultadoJugada r = GoRules.abandonar(estado, quien);
        if (!r.esValida()) {
            mensaje(Mensajes.motivo(r.getTipo()));
            return;
        }
        resultado = "Por abandono";
        Sonidos.sonar(Sonidos.Efecto.FIN);
        tablero.quitarRecuento();   // por si se abandona durante el recuento
        mensaje("");
        actualizarVista();
        Dialogo.avisar(this, "Fin de la partida", textoGanador() + " por abandono.");
    }

    /** Marca o desmarca como muerto todo el grupo de la piedra pulsada. */
    private void marcarGrupo(Point p) {
        Board b = estado.getTablero();
        if (b.get(p) == Piedra.VACIA) {
            return;
        }
        Set<Point> grupo = b.grupo(p).getPiedras();
        if (muertas.containsAll(grupo)) {
            muertas.removeAll(grupo);
        } else {
            muertas.addAll(grupo);
        }
        actualizarVista();
    }

    private void aceptarRecuento() {
        Score s = GoRules.finalizarRecuento(estado, muertas);
        resultado = textoPuntos(s);
        Sonidos.sonar(Sonidos.Efecto.FIN);
        mensaje("");
        actualizarVista();
        Dialogo.avisar(this, "Fin de la partida", textoGanador() + ".\n" + resultado.replace("<br>", "\n"));
    }

    /** Sin acuerdo en el recuento: se sigue jugando (juega quien pasó primero). */
    private void reanudar() {
        ResultadoJugada r = GoRules.reanudar(estado);
        if (!r.esValida()) {
            mensaje(Mensajes.motivo(r.getTipo()));
            return;
        }
        muertas.clear();
        muertasPropuestas = false;
        mensaje("Se reanuda la partida.");
        actualizarVista();
        comprobarIA();
    }

    /** Pone la ventana de acuerdo con el estado: tablero, textos y botones activos. */
    private void actualizarVista() {
        Fase fase = estado.getFase();
        boolean turnoDeLaIA = hayIA() && fase == Fase.JUGANDO && estado.getTurno() == colorIA;
        boolean pensando = ia.isPensando();

        if (fase == Fase.RECUENTO) {
            tablero.setRecuento(muertas, ScoreCalculator.territorio(estado.getTablero(), muertas));
        } else if (fase == Fase.JUGANDO) {
            tablero.quitarRecuento();
        }   // TERMINADA: se deja como estaba (si se ganó por puntos, sigue viéndose el recuento)
        tablero.setColorFantasma(fase == Fase.JUGANDO && !turnoDeLaIA ? estado.getTurno() : Piedra.VACIA);
        tablero.setEstado(estado);   // repinta

        switch (fase) {
            case JUGANDO -> {
                lblTurnoTitulo.setText(turnoDeLaIA ? "TURNO · LA IA PIENSA…" : "TURNO");
                lblTurno.setText(jugador(estado.getTurno()));
                lblTurno.setIcon(new IconoPiedra(estado.getTurno(), ICONO + 6));
            }
            case RECUENTO -> {
                lblTurnoTitulo.setText("FASE");
                lblTurno.setText("Recuento");
                lblTurno.setIcon(null);
            }
            case TERMINADA -> {
                Piedra g = estado.getGanador();
                lblTurnoTitulo.setText("GANADOR");
                lblTurno.setText(g == Piedra.VACIA ? "Empate" : jugador(g));
                lblTurno.setIcon(g == Piedra.VACIA ? null : new IconoPiedra(g, ICONO + 6));
            }
        }
        lblTurno.setIconTextGap(10);
        lblCapNegras.setText(String.valueOf(estado.getCapturas(Piedra.NEGRA)));
        lblCapBlancas.setText(String.valueOf(estado.getCapturas(Piedra.BLANCA)));

        if (fase == Fase.RECUENTO) {
            Score provisional = ScoreCalculator.calcular(estado.getTablero(), muertas, estado.getKomi());
            lblPuntosTitulo.setText("PUNTUACIÓN PROVISIONAL");
            lblPuntos.setText(html(textoPuntos(provisional)));
        } else if (fase == Fase.TERMINADA) {
            lblPuntosTitulo.setText("RESULTADO");
            lblPuntos.setText(html(resultado));
        } else {
            lblPuntosTitulo.setText("KOMI");
            lblPuntos.setText(html(estado.getKomi() + " puntos para las blancas"));
        }

        activar(btnPasar, fase == Fase.JUGANDO && !turnoDeLaIA, Tema.BOTON);
        activar(btnAbandonar, fase != Fase.TERMINADA, Tema.BOTON_ROJO);
        activar(btnAceptar, fase == Fase.RECUENTO && !pensando, Tema.BOTON_VERDE);
        activar(btnReanudar, fase == Fase.RECUENTO && !pensando, Tema.BOTON);
        activar(btnPista, fase == Fase.JUGANDO && !turnoDeLaIA, Tema.BOTON);

        comprobarAnalisis();
        mostrarAnalisis();
    }

    /**
     * Si es el turno de una persona y la posición no está analizada, la analiza en segundo
     * plano. Mientras piensa la IA no se analiza, para no quitarle tiempo de cálculo.
     */
    private void comprobarAnalisis() {
        int numero = estado.getNumeroJugada();
        boolean alDia = analisis != null && analisis.getNumeroJugada() == numero;
        if (estado.getFase() != Fase.JUGANDO || ia.isPensando() || alDia || jugadaEnAnalisis == numero) {
            return;
        }
        jugadaEnAnalisis = numero;
        analista.analizar(estado.copiar(), a -> {
            jugadaEnAnalisis = -1;
            analisis = a;
            mostrarAnalisis();
        });
    }

    /** Pinta lo que haya del análisis de la posición actual: barra, territorio y, si se pidió, la pista. */
    private void mostrarAnalisis() {
        boolean alDia = analisis != null && analisis.getNumeroJugada() == estado.getNumeroJugada()
                && estado.getFase() == Fase.JUGANDO;
        if (analisis != null) {
            barra.setProbabilidadNegras(analisis.getProbabilidadNegras());   // la última conocida, aunque sea vieja
        }
        tablero.setPropiedad(alDia && chkTerritorio.isSelected() ? analisis.getPropiedad() : null);
        if (alDia && pistaPedida) {
            pistaPedida = false;
            tablero.setPista(analisis.getMejor().orElse(null));
            mensaje(analisis.getMejor()
                    .map(p -> "Pista: la IA jugaría en "
                            + BoardPanel.nombreCasilla(p, estado.getTablero().getTamano()) + ".")
                    .orElse("Pista: la IA pasaría."));
        } else if (!alDia) {
            tablero.setPista(null);
        }
    }

    /** Pista: muestra la jugada de la IA en cuanto esté analizada la posición. */
    private void pedirPista() {
        pistaPedida = true;
        if (analisis == null || analisis.getNumeroJugada() != estado.getNumeroJugada()) {
            mensaje("La IA está pensando la pista…");
        }
        comprobarAnalisis();
        mostrarAnalisis();
    }

    /** Activa o desactiva un botón; desactivado se ve apagado. */
    private static void activar(JButton b, boolean activo, Color color) {
        b.setEnabled(activo);
        b.setBackground(activo ? color : Tema.BOTON_APAGADO);
    }


    private void mensaje(String texto) {
        lblMensaje.setText(html(texto));
    }

    /** HTML con ancho fijo para que JLabel parta las líneas largas. */
    private static String html(String texto) {
        return "<html><div style='width:" + (ANCHO_LATERAL - 80) + "px'>" + texto + "</div></html>";
    }

    private static String nombre(Piedra color) {
        return switch (color) {
            case NEGRA -> "Negras";
            case BLANCA -> "Blancas";
            case VACIA -> "Nadie";
        };
    }

    /** "Negras", o contra la IA "Negras (tú)" / "Blancas (IA)". */
    private String jugador(Piedra color) {
        if (!hayIA() || color == Piedra.VACIA) {
            return nombre(color);
        }
        return nombre(color) + (color == colorIA ? " (IA)" : " (tú)");
    }

    private String textoGanador() {
        Piedra g = estado.getGanador();
        if (g == Piedra.VACIA) {
            return "Empate";
        }
        String texto = "Ganan las " + nombre(g).toLowerCase();
        if (hayIA()) {
            texto += g == colorIA ? " (gana la IA)" : " (¡has ganado!)";
        }
        return texto;
    }

    // Getters
    /** @return true si se juega contra la IA */
    public boolean hayIA() {
        return colorIA != Piedra.VACIA;
    }

    /** @return con qué color juega la IA, o VACIA si juegan dos personas */
    public Piedra getColorIA() {
        return colorIA;
    }

    /** @return el estado de la partida (para los tests: no modificarlo desde fuera) */
    GameState getEstado() {
        return estado;
    }

    /** @return copia de las piedras marcadas como muertas */
    Set<Point> getMuertas() {
        return Set.copyOf(muertas);
    }

    /** @return true si la IA está pensando (una jugada o las muertas) */
    boolean isIAPensando() {
        return ia.isPensando();
    }

    /** Para los tests: hace la acción de un clic en el tablero. */
    void pulsar(Point p) {
        alPulsar(p);
    }

    /** Para los tests: hace la acción del botón Pasar. */
    void pulsarPasar() {
        pasar();
    }

    private static String textoPuntos(Score s) {
        return String.format("Negras %.1f<br>Blancas %.1f", s.getNegras(), s.getBlancas());
    }

    /** @return el último análisis que ha llegado, o null si aún no hay ninguno */
    Analisis getAnalisis() {
        return analisis;
    }

    /** Para los tests: pulsa el botón Pista. */
    void pulsarPista() {
        btnPista.doClick();
    }

    /** @return la probabilidad de las negras que muestra la barra (-1 si aún no hay) */
    double getProbabilidadMostrada() {
        return barra.getProbabilidadNegras();
    }
}
