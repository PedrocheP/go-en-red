package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.gui.IconoPrograma;
import es.uclm.go.common.gui.BoardPanel;
import es.uclm.go.common.gui.Dialogo;
import es.uclm.go.common.gui.IconoPiedra;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.gui.Sonidos;
import es.uclm.go.common.gui.Tarjeta;
import es.uclm.go.common.gui.Tema;
import es.uclm.go.common.gui.Textos;
import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Reloj;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.ResultadoJugada.Tipo;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.model.ScoreCalculator;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

/**
 * Ventana de una partida en red, para los dos jugadores y para los espectadores.
 * <p>
 * El cliente no recibe el tablero: guarda su propia copia del estado y le aplica con GoRules
 * lo que le cuenta el servidor (MOVED, PASSED, RESUMED...). Los clics y los botones solo
 * envían mensajes; nada se pinta hasta que el servidor lo confirma, así la copia nunca se
 * separa del estado del servidor. Todos los métodos se ejecutan en el hilo de Swing.
 * <p>
 * Modo automático: si está activado, cuando le toca al jugador piensa la IA (JugadorAutomatico,
 * en otro hilo) y la ventana envía su jugada como si se hubiera hecho clic. En el recuento,
 * la IA marca los grupos del rival que cree muertos y acepta; si luego cambian las marcas,
 * vuelve a aceptar lo que haya. Se puede activar y desactivar en mitad de la partida.
 */
public final class PartidaRedFrame extends JFrame implements PantallaCliente {

    // Constantes
    private static final int ANCHO_LATERAL = 300;
    private static final int ICONO = 18;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    /**
     * En el recuento, la IA acepta cuando las marcas llevan este tiempo sin cambiar. 💡 Así no
     * acepta a mitad de una tanda de marcas (las suyas o las del rival): cada DEAD reinicia la cuenta.
     */
    private static final int ESPERA_ACEPTAR_MS = 500;
    /** Cada cuánto se repintan los relojes mientras corre el tiempo. */
    private static final int REFRESCO_RELOJ_MS = 200;
    /** Por debajo de este tiempo principal el reloj se pone en rojo (en byo-yomi lo está siempre). */
    private static final long ALARMA_RELOJ_MS = 30_000;
    /** Segundos finales en los que suena el tictac. */
    private static final int SEGUNDOS_TICTAC = 10;
    private static final Font FUENTE_RELOJ = new Font(Font.MONOSPACED, Font.BOLD, 24);

    // Atributos
    private final ClienteGo cliente;
    private final SalaFrame sala;
    private final int id;
    private final String nombreNegras;
    private final String nombreBlancas;
    /** Con qué color juego yo; VACIA si solo estoy mirando. */
    private final Piedra miColor;

    private GameState estado;
    /** La posición de antes de cada jugada y cada pase recibidos, por si se deshacen (UNDONE). */
    private final java.util.Deque<GameState> anteriores = new java.util.ArrayDeque<>();
    private boolean deshacerPedido;      // hemos pedido deshacer y esperamos respuesta
    private boolean rivalPideDeshacer;   // el rival lo ha pedido: el botón sirve para concederlo
    /** Copia local del reloj del servidor: se pone en hora con cada CLOCK y entre medias cuenta sola. */
    private final Reloj reloj;
    private long ultimoTictac = -1;   // el último segundo en el que sonó el tictac
    private final Timer temporizadorReloj = new Timer(REFRESCO_RELOJ_MS, e -> pintarRelojes());
    private final BoardPanel tablero;
    private final Set<Point> muertas = new HashSet<>();   // la última lista DEAD recibida
    private boolean aceptaNegras;
    private boolean aceptaBlancas;
    private String resultado = "";   // detalle del final ("Por abandono" o los puntos)

    private final JugadorAutomatico ia;
    private boolean automatico;
    private int jugadaEnviada = -1;      // número de jugada para el que la IA ya envió MOVE o PASS
    private boolean muertasMarcadas;     // la IA ya marcó las muertas en este recuento
    private final Timer temporizadorAceptar = new Timer(ESPERA_ACEPTAR_MS, e -> aceptarComoIA());

    private final JLabel lblJugadorNegras = Tema.texto("", Tema.NORMAL);
    private final JLabel lblJugadorBlancas = Tema.texto("", Tema.NORMAL);
    private final JLabel lblCapNegras = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblCapBlancas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblRelojNegras = Tema.texto("", FUENTE_RELOJ);
    private final JLabel lblRelojBlancas = Tema.texto("", FUENTE_RELOJ);
    private final JLabel lblPeriodosNegras = Tema.texto(" ", Tema.PEQUENA);
    private final JLabel lblPeriodosBlancas = Tema.texto(" ", Tema.PEQUENA);
    private final JLabel lblTurnoTitulo = Tema.encabezado("");
    private final JLabel lblTurno = Tema.texto("", Tema.TITULO);
    private final JLabel lblPuntosTitulo = Tema.encabezado("");
    private final JLabel lblPuntos = Tema.texto("", Tema.NORMAL);
    private final JLabel lblMensaje = Tema.texto(" ", Tema.NORMAL);

    private final JTextArea areaChat = new JTextArea();
    private final JTextField txtChat = Tema.campo(new JTextField());

    private final JButton btnPasar = Tema.boton("Pasar", Tema.BOTON);
    private final JButton btnAbandonar = Tema.boton("Abandonar", Tema.BOTON_ROJO);
    private final JButton btnAceptar = Tema.boton("Aceptar", Tema.BOTON_VERDE);
    private final JButton btnReanudar = Tema.boton("Reanudar", Tema.BOTON);
    private final JButton btnRevancha = Tema.boton("Revancha", Tema.BOTON_VERDE);
    private final JButton btnDeshacer = Tema.boton("Deshacer", Tema.BOTON);
    private boolean revanchaPedida;
    private final JButton btnVolver = Tema.boton("Volver a la sala", Tema.BOTON);
    private final JButton btnEnviar = Tema.boton("Enviar", Tema.BOTON);
    private final JCheckBox chkAutomatico = Tema.casilla(new JCheckBox("Modo automático"));
    private final JCheckBox chkSonido = Tema.casilla(new JCheckBox("Sonido"));
    private final JComboBox<NivelIA> cmbNivel = Tema.combo(new JComboBox<>(NivelIA.values()));

    // Constructores
    /**
     * Crea la ventana a partir del mensaje START, sin modo automático. No la muestra: eso lo hace
     * quien la crea.
     *
     * @param cliente el cliente conectado
     * @param sala    la sala, a la que se vuelve al salir y a la que se reenvían PLAYERS, GAMES y STATS
     * @param start   START|id|tamaño|komi|negras|blancas|NEGRA/BLANCA/ESPECTADOR
     */
    public PartidaRedFrame(ClienteGo cliente, SalaFrame sala, Mensaje start) {
        this(cliente, sala, start, false, NivelIA.NORMAL, JugadorAutomatico.PAUSA_MS);
    }

    /**
     * Crea la ventana a partir del mensaje START. No la muestra: eso lo hace quien la crea.
     *
     * @param cliente    el cliente conectado
     * @param sala       la sala, a la que se vuelve al salir y a la que se reenvían PLAYERS, GAMES y STATS
     * @param start      START|id|tamaño|komi|negras|blancas|NEGRA/BLANCA/ESPECTADOR
     * @param automatico si empieza jugando la IA (no se tiene en cuenta para los espectadores)
     * @param nivel      el nivel de la IA
     * @param pausaIaMs  pausa mínima por jugada de la IA (JugadorAutomatico.PAUSA_MS; 0 en los tests)
     */
    public PartidaRedFrame(ClienteGo cliente, SalaFrame sala, Mensaje start, boolean automatico,
                           NivelIA nivel, long pausaIaMs) {
        this.cliente = cliente;
        this.sala = sala;
        this.id = start.getEntero(0);
        this.nombreNegras = start.getCampo(3);
        this.nombreBlancas = start.getCampo(4);
        String papel = start.getCampo(5);
        this.miColor = papel.equals(Protocol.ROL_ESPECTADOR) ? Piedra.VACIA : Piedra.valueOf(papel);
        this.estado = new GameState(start.getEntero(1), start.getDecimal(2),
                start.getNumeroCampos() < 10 ? 0 : start.getEntero(9));   // sin el campo: sin hándicap
        // Un START sin los campos de tiempo es una partida sin límite
        this.reloj = new Reloj(start.getNumeroCampos() < 9 ? ControlTiempo.SIN_LIMITE
                : new ControlTiempo(start.getEntero(6), start.getEntero(7), start.getEntero(8)));
        this.tablero = new BoardPanel(estado);
        tablero.setListener(this::alPulsar);
        this.ia = new JugadorAutomatico(nivel, pausaIaMs, this::falloDeLaIA);
        this.automatico = automatico && esJugador();
        chkAutomatico.setSelected(this.automatico);
        chkSonido.setSelected(Preferencias.get().isSonido());
        cmbNivel.setSelectedItem(nivel);
        temporizadorAceptar.setRepeats(false);

        IconoPrograma.ponerEn(this);
        setTitle("Go en red - Partida " + id + ": " + nombreNegras + " contra " + nombreBlancas);
        JPanel raiz = new JPanel(new BorderLayout());
        raiz.setBackground(Tema.FONDO);
        raiz.add(tablero, BorderLayout.CENTER);
        raiz.add(crearLateral(), BorderLayout.EAST);
        setContentPane(raiz);

        btnPasar.addActionListener(e -> cliente.enviar(new Mensaje(Comando.PASS)));
        btnAbandonar.addActionListener(e -> abandonar());
        btnAceptar.addActionListener(e -> cliente.enviar(new Mensaje(Comando.ACCEPT)));
        btnReanudar.addActionListener(e -> cliente.enviar(new Mensaje(Comando.RESUME)));
        btnRevancha.addActionListener(e -> pedirRevancha());
        btnDeshacer.addActionListener(e -> pulsarDeshacer());
        btnVolver.addActionListener(e -> volverALaSala());
        btnEnviar.addActionListener(e -> enviarChat());
        txtChat.addActionListener(e -> enviarChat());   // Intro en el campo también envía
        chkAutomatico.addActionListener(e -> setAutomatico(chkAutomatico.isSelected()));
        chkSonido.addActionListener(e -> Preferencias.get().setSonido(chkSonido.isSelected()));
        cmbNivel.addActionListener(e -> cambiarNivel((NivelIA) cmbNivel.getSelectedItem()));

        // La X hace lo mismo que "Volver a la sala" (que puede pedir confirmación)
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                volverALaSala();
            }
        });

        if (esJugador()) {
            anadirAviso("Partida " + id + ". Juegas con " + nombre(miColor).toLowerCase() + ". "
                    + (estado.getHandicap() == 0 ? "Empiezan las negras."
                    : "Las negras tienen " + estado.getHandicap() + " piedras de ventaja y empiezan las blancas."));
            if (this.automatico) {
                anadirAviso("Modo automático: juega la IA (" + nivel + ").");
            }
        } else {
            anadirAviso("Partida " + id + ". Estás mirando: " + nombreNegras + " (negras) contra "
                    + nombreBlancas + " (blancas).");
        }
        if (reloj.getControl().tieneLimite()) {
            anadirAviso("Tiempo: " + reloj.getControl() + ".");
            temporizadorReloj.start();
        }
        actualizarVista();
        comprobarIA();
        setSize(1000, 760);
        setMinimumSize(new Dimension(820, 600));
        setLocationRelativeTo(null);
    }

    // Metodos
    /** Lo que llega del servidor mientras estamos en la partida. */
    @Override
    public void recibir(Mensaje m) {
        switch (m.getComando()) {
            case MOVED -> aplicarJugada(Piedra.valueOf(m.getCampo(0)), new Point(m.getEntero(1), m.getEntero(2)));
            case PASSED -> aplicarPase(Piedra.valueOf(m.getCampo(0)));
            case SCORING -> empezarRecuento();
            case DEAD -> setMuertas(m.getLista(0));
            case ACCEPTED -> aceptar(Piedra.valueOf(m.getCampo(0)));
            case RESUMED -> reanudar();
            case INVALID -> jugadaNoValida(Tipo.valueOf(m.getCampo(0)));
            case CLOCK -> ponerEnHora(m);
            case UNDO -> {
                rivalPideDeshacer = true;
                anadirAviso(nombreDe(Piedra.valueOf(m.getCampo(0))) + " pide deshacer su última jugada. "
                        + "Pulsa «Permitir deshacer» para concederlo o juega para seguir.");
            }
            case UNDO_DECLINE -> {
                deshacerPedido = false;
                anadirAviso("Tu rival no ha permitido deshacer.");
            }
            case UNDONE -> deshacerUltima(Piedra.valueOf(m.getCampo(0)));
            case REMATCH -> anadirAviso(m.getCampo(0) + " quiere la revancha. Pulsa Revancha para aceptarla.");
            case START -> {
                // Empieza otra partida (la revancha): esta ventana se cierra y la sala abre la nueva
                dispose();
                sala.abrirOtraPartida(m, automatico, (NivelIA) cmbNivel.getSelectedItem());
                return;
            }
            case AWAY -> anadirAviso(nombreDe(Piedra.valueOf(m.getCampo(0))) + " ha perdido la conexión. Tiene "
                    + m.getEntero(1) + " s para volver; si no, pierde la partida.");
            case BACK -> anadirAviso(nombreDe(Piedra.valueOf(m.getCampo(0))) + " ha vuelto a la partida.");
            case GAME_OVER -> terminar(Piedra.valueOf(m.getCampo(0)), m.getCampo(1), m.getDecimal(2), m.getDecimal(3));
            case CHAT -> anadirLinea(m.getCampo(0) + ": " + m.getResto(1));
            case INFO -> anadirAviso(m.getResto(0));
            case ERROR -> {
                mensaje("No se ha podido: " + m.getResto(0));
                revanchaPedida = false;   // si el error era de la revancha, se puede volver a pedir
            }
            case PLAYERS, GAMES, STATS -> sala.recibir(m);   // para que la sala esté al día al volver
            default -> { }   // el resto (RANKING...) no se pide desde esta ventana
        }
        actualizarVista();
        comprobarIA();
    }

    /** Al cerrar la ventana, la IA deja de pensar. */
    @Override
    public void dispose() {
        ia.cancelar();
        temporizadorAceptar.stop();
        temporizadorReloj.stop();
        super.dispose();
    }

    /** Se ha cortado la conexión y se está intentando volver a entrar: el servidor nos espera un rato. */
    @Override
    public void reconectando() {
        anadirAviso("Se ha perdido la conexión con el servidor. Reconectando…");
        mensaje("Sin conexión. Reconectando…");
    }

    /**
     * Hemos vuelto a entrar: esta ventana se cierra y la sala abrirá otra con la partida al
     * día cuando llegue su START (si el servidor ya no nos esperaba, nos quedamos en la sala).
     */
    @Override
    public void reconectado() {
        dispose();
        sala.reconectadoDesdeLaPartida(automatico, (NivelIA) cmbNivel.getSelectedItem());
    }

    /** Se ha caído el servidor o la red: cierra la partida y deja que la sala lo avise. */
    @Override
    public void conexionPerdida() {
        dispose();
        sala.conexionPerdida();
    }

    /** MOVED: aplica la jugada a nuestra copia del estado. */
    private void aplicarJugada(Piedra color, Point p) {
        anteriores.push(estado.copiar());
        int capturasAntes = estado.getCapturas(color);
        deshacerPedido = false;      // cualquier jugada responde a una petición pendiente
        rivalPideDeshacer = false;
        ResultadoJugada r = GoRules.jugar(estado, color, p);
        if (!r.esValida()) {   // no debería pasar: el servidor ya la ha validado
            mensaje("Jugada recibida no válida (" + Mensajes.motivo(r.getTipo()) + ").");
        } else if (!r.getCapturadas().isEmpty()) {
            mensaje(nombreDe(color) + " captura " + r.getCapturadas().size() + " piedra(s).");
        } else {
            mensaje(" ");
        }
        Sonidos.sonar(estado.getCapturas(color) > capturasAntes ? Sonidos.Efecto.CAPTURA : Sonidos.Efecto.PIEDRA);
    }

    /** PASSED: aplica el pase. Si es el segundo seguido, la copia pasa sola al recuento. */
    private void aplicarPase(Piedra color) {
        anteriores.push(estado.copiar());
        deshacerPedido = false;
        rivalPideDeshacer = false;
        GoRules.pasar(estado, color);
        Sonidos.sonar(Sonidos.Efecto.PASE);
        anadirAviso(nombreDe(color) + " pasa.");
        mensaje(nombreDe(color) + " pasa.");
    }

    /** SCORING: empieza el recuento con ninguna piedra marcada. */
    private void empezarRecuento() {
        muertas.clear();
        aceptaNegras = false;
        aceptaBlancas = false;
        muertasMarcadas = false;
        anadirAviso("Dos pases seguidos: empieza el recuento.");
        if (automatico) {
            mensaje("La IA está buscando los grupos muertos…");
        } else if (esJugador()) {
            mensaje("Haz clic en los grupos muertos para marcarlos y pulsa «Aceptar». "
                    + "Si no estás de acuerdo, «Reanudar».");
        } else {
            mensaje("Los jugadores están marcando los grupos muertos.");
        }
    }

    /** DEAD: la lista completa de piedras muertas. Cualquier cambio anula las aceptaciones. */
    private void setMuertas(List<List<String>> lista) {
        muertas.clear();
        for (List<String> par : lista) {
            muertas.add(new Point(Integer.parseInt(par.get(0)), Integer.parseInt(par.get(1))));
        }
        aceptaNegras = false;
        aceptaBlancas = false;
        if (automatico && muertasMarcadas) {
            temporizadorAceptar.restart();   // han cambiado las marcas: la IA volverá a aceptar
        }
    }

    /** ACCEPTED: un jugador está de acuerdo con las piedras marcadas. */
    private void aceptar(Piedra color) {
        if (color == Piedra.NEGRA) {
            aceptaNegras = true;
        } else {
            aceptaBlancas = true;
        }
        anadirAviso(nombreDe(color) + " acepta el recuento.");
    }

    /** RESUMED: no hubo acuerdo y se sigue jugando. */
    private void reanudar() {
        GoRules.reanudar(estado);
        muertas.clear();
        aceptaNegras = false;
        aceptaBlancas = false;
        muertasMarcadas = false;
        temporizadorAceptar.stop();
        anadirAviso("Se reanuda la partida.");
        mensaje("Se reanuda la partida.");
    }

    /**
     * GAME_OVER: termina también nuestra copia, para que la ventana quede como el servidor.
     * Por puntos, con las muertas acordadas; por abandono o desconexión, pierde el rival del ganador.
     */
    private void terminar(Piedra ganador, String motivo, double puntosNegras, double puntosBlancas) {
        reloj.parar();
        temporizadorReloj.stop();
        Sonidos.sonar(Sonidos.Efecto.FIN);
        boolean porPuntos = motivo.equals(Protocol.MOTIVO_PUNTOS);
        if (porPuntos && estado.getFase() == Fase.RECUENTO) {
            GoRules.finalizarRecuento(estado, muertas);
            resultado = textoPuntos(puntosNegras, puntosBlancas);
        } else {
            GoRules.abandonar(estado, ganador.opuesta());
            resultado = textoMotivo(motivo);
            tablero.quitarRecuento();   // si se abandona en el recuento, no se deja a medias
        }
        String quien = ganador == Piedra.VACIA ? "Empate" : "Gana " + nombreDe(ganador);
        anadirAviso("Partida terminada. " + quien + " (" + textoMotivo(motivo).toLowerCase() + ").");
        if (!esJugador()) {
            mensaje(quien + ".");
        } else if (ganador == Piedra.VACIA) {
            mensaje("Empate.");
        } else {
            mensaje(ganador == miColor ? "¡Has ganado!" : "Has perdido.");
        }
    }

    /** INVALID: la jugada no vale. Si la había propuesto la IA, se desactiva el modo automático. */
    private void jugadaNoValida(Tipo motivo) {
        if (automatico) {
            falloDeLaIA("La IA ha propuesto una jugada no válida (" + Mensajes.motivo(motivo) + ").");
        } else {
            mensaje(Mensajes.motivo(motivo));
        }
    }

    /**
     * Decide si la IA tiene algo que hacer: pensar la jugada (si me toca y aún no la ha enviado)
     * o, en el recuento, buscar las piedras muertas (una vez por recuento).
     */
    private void comprobarIA() {
        if (!automatico) {
            return;
        }
        switch (estado.getFase()) {
            case JUGANDO -> {
                int numero = estado.getNumeroJugada();
                if (estado.getTurno() == miColor && jugadaEnviada != numero && !ia.isPensando()) {
                    ia.pensar(estado.copiar(), jugada -> jugarComoIA(numero, jugada));
                }
            }
            case RECUENTO -> {
                if (!muertasMarcadas && !ia.isPensando()) {
                    ia.estimarMuertas(estado.copiar(), this::marcarComoIA);
                }
            }
            case TERMINADA -> {
                ia.cancelar();
                temporizadorAceptar.stop();
            }
        }
    }

    /**
     * La IA ha decidido: envía MOVE o PASS, salvo que mientras pensaba haya cambiado la
     * partida (ha terminado, se ha desactivado el modo automático...).
     */
    private void jugarComoIA(int numero, Optional<Point> jugada) {
        if (!automatico || estado.getFase() != Fase.JUGANDO || estado.getTurno() != miColor
                || estado.getNumeroJugada() != numero) {
            return;
        }
        jugadaEnviada = numero;
        if (jugada.isPresent()) {
            Point p = jugada.get();
            cliente.enviar(new Mensaje(Comando.MOVE, String.valueOf(p.getX()), String.valueOf(p.getY())));
        } else {
            cliente.enviar(new Mensaje(Comando.PASS));
        }
        actualizarVista();
    }

    /**
     * La IA ha estimado las piedras muertas: marca los grupos del rival que no estén ya marcados
     * (los propios los marca el rival, si quiere) y, cuando las marcas dejen de cambiar, acepta.
     */
    private void marcarComoIA(Set<Point> estimadas) {
        if (!automatico || estado.getFase() != Fase.RECUENTO || muertasMarcadas) {
            return;
        }
        muertasMarcadas = true;
        Piedra rival = miColor.opuesta();
        Set<Point> cubiertas = new HashSet<>();   // piedras de grupos ya marcados (o ya enviados)
        int grupos = 0;
        for (Point p : estimadas) {
            if (estado.getTablero().get(p) == rival && !muertas.contains(p) && !cubiertas.contains(p)) {
                cubiertas.addAll(estado.getTablero().grupo(p).getPiedras());
                cliente.enviar(new Mensaje(Comando.MARK, String.valueOf(p.getX()), String.valueOf(p.getY())));
                grupos++;
            }
        }
        mensaje(grupos == 0 ? "La IA no ve grupos muertos del rival y acepta el recuento."
                : "La IA marca " + grupos + (grupos == 1 ? " grupo muerto" : " grupos muertos")
                        + " del rival y acepta.");
        temporizadorAceptar.restart();
    }

    /** Las marcas llevan un rato sin cambiar: la IA acepta (si no lo ha hecho ya). */
    private void aceptarComoIA() {
        if (automatico && estado.getFase() == Fase.RECUENTO && muertasMarcadas && !haAceptado(miColor)) {
            cliente.enviar(new Mensaje(Comando.ACCEPT));
        }
    }

    /** Activa o desactiva el modo automático (también a mitad de partida). */
    private void setAutomatico(boolean activo) {
        if (activo == automatico || !esJugador()) {
            return;
        }
        automatico = activo;
        chkAutomatico.setSelected(activo);
        if (activo) {
            anadirAviso("Modo automático activado: juega la IA (" + ia.getNivel() + ").");
        } else {
            ia.cancelar();
            temporizadorAceptar.stop();
            muertasMarcadas = false;
            jugadaEnviada = -1;
            anadirAviso("Modo automático desactivado: vuelves a jugar tú.");
        }
        actualizarVista();
        comprobarIA();
    }

    /** Cambia el nivel. Si la IA estaba pensando, empieza de nuevo con el nivel nuevo. */
    private void cambiarNivel(NivelIA nivel) {
        if (nivel == ia.getNivel()) {
            return;
        }
        ia.setNivel(nivel);
        if (automatico) {
            anadirAviso("Nivel de la IA: " + nivel + ".");
        }
        comprobarIA();
    }

    /** La IA ha fallado: se desactiva el modo automático y se avisa. */
    private void falloDeLaIA(String texto) {
        setAutomatico(false);
        mensaje(texto + " Modo automático desactivado.");
    }

    /** Clic en el tablero: MOVE durante la partida (en mi turno) y MARK durante el recuento. */
    private void alPulsar(Point p) {
        if (!esJugador()) {
            return;   // los espectadores solo miran
        }
        switch (estado.getFase()) {
            case JUGANDO -> {
                if (automatico) {
                    mensaje("Está jugando la IA: desactiva el modo automático para jugar tú.");
                } else if (estado.getTurno() != miColor) {
                    mensaje(Mensajes.motivo(Tipo.NO_ES_TU_TURNO));
                } else {
                    cliente.enviar(new Mensaje(Comando.MOVE, String.valueOf(p.getX()), String.valueOf(p.getY())));
                }
            }
            case RECUENTO -> {
                if (estado.getTablero().get(p) != Piedra.VACIA) {
                    cliente.enviar(new Mensaje(Comando.MARK, String.valueOf(p.getX()), String.valueOf(p.getY())));
                }
            }
            case TERMINADA -> { }   // la partida ha acabado: los clics no hacen nada
        }
    }

    /** Pide confirmación y envía RESIGN. La ventana sigue abierta hasta que llega GAME_OVER. */
    private void abandonar() {
        if (Dialogo.confirmar(this, "Abandonar", "¿Seguro que quieres abandonar? Perderás la partida.",
                "Abandonar", "Seguir jugando")) {
            cliente.enviar(new Mensaje(Comando.RESIGN));
        }
    }

    /** Deshacer: pide deshacer nuestra última jugada o, si lo ha pedido el rival, lo concede. */
    private void pulsarDeshacer() {
        if (!rivalPideDeshacer) {
            deshacerPedido = true;
        }
        rivalPideDeshacer = false;
        cliente.enviar(new Mensaje(Comando.UNDO));
        actualizarVista();
    }

    /** UNDONE: se ha deshecho la última jugada de ese color; volvemos a la posición anterior. */
    private void deshacerUltima(Piedra color) {
        if (anteriores.isEmpty()) {
            return;   // no debería pasar: el servidor solo deshace jugadas que hemos recibido
        }
        estado = anteriores.pop();
        deshacerPedido = false;
        rivalPideDeshacer = false;
        jugadaEnviada = -1;   // si juega la IA, tiene que volver a pensar esta posición
        anadirAviso("Se ha deshecho la última jugada de " + nombreDe(color) + ".");
        mensaje("Jugada deshecha.");
    }

    /** Pide la revancha al rival (o la acepta, si ya la había pedido él). */
    private void pedirRevancha() {
        revanchaPedida = true;
        cliente.enviar(new Mensaje(Comando.REMATCH));
        actualizarVista();
    }

    /**
     * Vuelve a la sala. Si la partida sigue, envía LEAVE (para un jugador es abandonar, así que
     * antes lo confirma). Si ya ha terminado no envía nada: el servidor ya nos ha sacado de ella.
     */
    private void volverALaSala() {
        if (estado.getFase() != Fase.TERMINADA) {
            if (esJugador()) {
                if (!Dialogo.confirmar(this, "Volver a la sala",
                        "La partida no ha terminado: si sales, la pierdes por abandono.",
                        "Salir y abandonar", "Seguir jugando")) {
                    return;
                }
            }
            cliente.enviar(new Mensaje(Comando.LEAVE));
        }
        dispose();
        sala.volverDeLaPartida();
    }

    /**
     * Envía lo escrito en el chat de la partida. No se pinta aquí: se pinta cuando el servidor
     * lo reenvía, así todos ven los mensajes en el mismo orden.
     */
    private void enviarChat() {
        String texto = txtChat.getText().trim();
        if (texto.isEmpty()) {
            return;
        }
        cliente.enviar(new Mensaje(Comando.CHAT, texto));
        txtChat.setText("");
    }

    /** Pone la ventana de acuerdo con el estado: tablero, textos y botones activos. */
    private void actualizarVista() {
        Fase fase = estado.getFase();
        boolean miTurno = esJugador() && fase == Fase.JUGANDO && estado.getTurno() == miColor;
        boolean turnoDeLaIA = miTurno && automatico;

        if (fase == Fase.RECUENTO) {
            tablero.setRecuento(muertas, ScoreCalculator.territorio(estado.getTablero(), muertas));
        } else if (fase == Fase.JUGANDO) {
            tablero.quitarRecuento();
        }   // TERMINADA: se deja como estaba (si se ganó por puntos, sigue viéndose el recuento)
        tablero.setColorFantasma(miTurno && !automatico ? miColor : Piedra.VACIA);
        tablero.setEstado(estado);   // repinta

        switch (fase) {
            case JUGANDO -> {
                lblTurnoTitulo.setText(turnoDeLaIA ? "TURNO · LA IA ESTÁ PENSANDO…"
                        : miTurno ? "TURNO · TE TOCA" : "TURNO");
                lblTurno.setText(nombreDe(estado.getTurno()));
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
                lblTurno.setText(g == Piedra.VACIA ? "Empate" : nombreDe(g));
                lblTurno.setIcon(g == Piedra.VACIA ? null : new IconoPiedra(g, ICONO + 6));
            }
        }
        lblTurno.setIconTextGap(10);

        boolean enRecuento = fase == Fase.RECUENTO;
        lblJugadorNegras.setText(textoJugador(Piedra.NEGRA) + (enRecuento && aceptaNegras ? "  ✓" : ""));
        lblJugadorBlancas.setText(textoJugador(Piedra.BLANCA) + (enRecuento && aceptaBlancas ? "  ✓" : ""));
        lblCapNegras.setText(String.valueOf(estado.getCapturas(Piedra.NEGRA)));
        lblCapBlancas.setText(String.valueOf(estado.getCapturas(Piedra.BLANCA)));
        pintarRelojes();

        if (enRecuento) {
            Score provisional = ScoreCalculator.calcular(estado.getTablero(), muertas, estado.getKomi());
            lblPuntosTitulo.setText("PUNTUACIÓN PROVISIONAL");
            lblPuntos.setText(html(textoPuntos(provisional.getNegras(), provisional.getBlancas())));
        } else if (fase == Fase.TERMINADA) {
            lblPuntosTitulo.setText("RESULTADO");
            lblPuntos.setText(html(resultado));
        } else {
            lblPuntosTitulo.setText("KOMI");
            lblPuntos.setText(html(Protocol.formatearDecimal(estado.getKomi()) + " puntos para las blancas"));
        }

        boolean yaAcepte = miColor == Piedra.NEGRA ? aceptaNegras : aceptaBlancas;
        activar(btnPasar, miTurno && !automatico, Tema.BOTON);
        activar(btnAbandonar, esJugador() && fase != Fase.TERMINADA, Tema.BOTON_ROJO);
        activar(btnAceptar, esJugador() && enRecuento && !yaAcepte, Tema.BOTON_VERDE);
        activar(btnReanudar, esJugador() && enRecuento, Tema.BOTON);
        activar(btnRevancha, esJugador() && fase == Fase.TERMINADA && !revanchaPedida, Tema.BOTON_VERDE);
        // Se puede pedir justo después de jugar (le toca al rival); conceder, cuando lo pide el rival
        boolean puedoPedir = esJugador() && !automatico && fase == Fase.JUGANDO && !anteriores.isEmpty()
                && estado.getTurno() != miColor && !deshacerPedido;
        activar(btnDeshacer, rivalPideDeshacer && fase == Fase.JUGANDO || puedoPedir,
                rivalPideDeshacer ? Tema.BOTON_VERDE : Tema.BOTON);
        btnDeshacer.setText(rivalPideDeshacer ? "Permitir deshacer" : deshacerPedido ? "Deshacer pedido" : "Deshacer");
        btnRevancha.setText(revanchaPedida ? "Revancha pedida" : "Revancha");
    }

    /**
     * CLOCK|enMarcha|principal, periodos y reloj de negras|principal, periodos y reloj de blancas:
     * pone en hora la copia local del reloj.
     */
    private void ponerEnHora(Mensaje m) {
        reloj.sincronizar(Piedra.valueOf(m.getCampo(0)),
                new long[] {Long.parseLong(m.getCampo(1)), m.getEntero(2), Long.parseLong(m.getCampo(3))},
                new long[] {Long.parseLong(m.getCampo(4)), m.getEntero(5), Long.parseLong(m.getCampo(6))});
    }

    /** Escribe lo que marca cada reloj. Lo llama el temporizador varias veces por segundo. */
    private void pintarRelojes() {
        if (!reloj.getControl().tieneLimite()) {
            return;
        }
        pintarReloj(Piedra.NEGRA, lblRelojNegras, lblPeriodosNegras);
        pintarReloj(Piedra.BLANCA, lblRelojBlancas, lblPeriodosBlancas);
    }

    /** El reloj de un jugador: en rojo si le queda poco, y apagado si no es su turno. */
    private void pintarReloj(Piedra color, JLabel lblReloj, JLabel lblPeriodos) {
        boolean byoyomi = reloj.estaEnByoyomi(color);
        long restante = reloj.getRestanteMs(color);
        lblReloj.setText(Textos.reloj(restante));
        int periodos = reloj.getPeriodos(color);
        if (reloj.haCaido(color)) {
            lblPeriodos.setText("SIN TIEMPO");
        } else if (byoyomi) {
            lblPeriodos.setText(periodos == 1 ? "ÚLTIMO PERIODO" : "BYO-YOMI · QUEDAN " + periodos);
        } else {
            lblPeriodos.setText(periodos == 0 ? " " : "+ " + periodos + "x" + reloj.getControl().getByoyomiS() + " s");
        }
        boolean alarma = byoyomi || reloj.haCaido(color) || restante <= ALARMA_RELOJ_MS;
        boolean corre = reloj.getEnMarcha() == color;
        if (corre && color == miColor) {
            tictac(restante, byoyomi || reloj.getPeriodos(color) == 0);
        }
        lblReloj.setForeground(alarma ? Tema.ERROR : corre ? Tema.TEXTO : Tema.TEXTO_SUAVE);
        lblPeriodos.setForeground(alarma ? Tema.ERROR : Tema.TEXTO_SUAVE);
    }

    /**
     * En los últimos 10 segundos de nuestro reloj (si ya no queda más tiempo detrás, o en
     * byo-yomi), suena un tictac cada segundo.
     */
    private void tictac(long restanteMs, boolean ultimoTramo) {
        long segundo = (restanteMs + 999) / 1000;
        if (ultimoTramo && segundo <= SEGUNDOS_TICTAC && segundo > 0 && segundo != ultimoTictac) {
            ultimoTictac = segundo;
            Sonidos.sonar(Sonidos.Efecto.TICTAC);
        }
    }

    /** Tarjeta de los relojes: el de las negras a la izquierda y el de las blancas a la derecha. */
    private Tarjeta crearRelojes() {
        lblRelojNegras.setIcon(new IconoPiedra(Piedra.NEGRA, ICONO));
        lblRelojBlancas.setIcon(new IconoPiedra(Piedra.BLANCA, ICONO));
        lblRelojNegras.setIconTextGap(8);
        lblRelojBlancas.setIconTextGap(8);
        Tarjeta relojes = new Tarjeta();
        relojes.add(filaDosColumnas(lblRelojNegras, lblRelojBlancas));
        relojes.add(Box.createVerticalStrut(2));
        relojes.add(filaDosColumnas(lblPeriodosNegras, lblPeriodosBlancas));
        relojes.setVisible(reloj.getControl().tieneLimite());
        return relojes;
    }

    /** Columna derecha: jugadores, relojes, turno, puntos, aviso, chat y botones. */
    private JPanel crearLateral() {
        lblMensaje.setForeground(Tema.TEXTO_SUAVE);

        Tarjeta jugadores = new Tarjeta();
        jugadores.add(filaDosColumnas(Tema.encabezado("Jugadores"), Tema.encabezado("Capturas")));
        jugadores.add(Box.createVerticalStrut(6));
        lblJugadorNegras.setIcon(new IconoPiedra(Piedra.NEGRA, ICONO));
        lblJugadorBlancas.setIcon(new IconoPiedra(Piedra.BLANCA, ICONO));
        lblJugadorNegras.setIconTextGap(8);
        lblJugadorBlancas.setIconTextGap(8);
        jugadores.add(filaDosColumnas(lblJugadorNegras, lblCapNegras));
        jugadores.add(Box.createVerticalStrut(4));
        jugadores.add(filaDosColumnas(lblJugadorBlancas, lblCapBlancas));

        Tarjeta turno = new Tarjeta();
        turno.add(lblTurnoTitulo);
        turno.add(Box.createVerticalStrut(6));
        turno.add(lblTurno);

        Tarjeta puntos = new Tarjeta();
        puntos.add(lblPuntosTitulo);
        puntos.add(Box.createVerticalStrut(6));
        puntos.add(lblPuntos);

        JPanel arriba = new JPanel();
        arriba.setLayout(new BoxLayout(arriba, BoxLayout.Y_AXIS));
        arriba.setOpaque(false);
        JComponent[] componentes = {jugadores, crearRelojes(), turno, puntos, lblMensaje};
        for (JComponent c : componentes) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
            arriba.add(c);
            if (c.isVisible()) {
                arriba.add(Box.createVerticalStrut(10));
            }
        }

        // Botones: Pasar | Abandonar, Aceptar | Reanudar y debajo Volver a todo lo ancho.
        // Los espectadores solo tienen Volver.
        JPanel botones = new JPanel(new GridLayout(0, 2, 8, 8));
        botones.setOpaque(false);
        botones.add(btnPasar);
        botones.add(btnAbandonar);
        botones.add(btnAceptar);
        botones.add(btnReanudar);
        botones.add(btnDeshacer);
        botones.add(btnRevancha);
        botones.setVisible(esJugador());
        JPanel filaIA = new JPanel(new BorderLayout(8, 0));
        filaIA.setOpaque(false);
        filaIA.add(chkAutomatico, BorderLayout.WEST);
        filaIA.add(cmbNivel, BorderLayout.CENTER);
        filaIA.setVisible(esJugador());
        // El sonido se puede quitar sin salir de la partida (también los espectadores)
        JPanel opciones = new JPanel(new GridLayout(0, 1, 0, 6));
        opciones.setOpaque(false);
        opciones.add(chkSonido);
        opciones.add(filaIA);
        JPanel abajo = new JPanel(new BorderLayout(0, 8));
        abajo.setOpaque(false);
        abajo.add(opciones, BorderLayout.NORTH);
        abajo.add(botones, BorderLayout.CENTER);
        abajo.add(btnVolver, BorderLayout.SOUTH);

        JPanel lateral = new JPanel(new BorderLayout(0, 10));
        lateral.setBackground(Tema.FONDO);
        lateral.setBorder(new EmptyBorder(16, 4, 16, 16));
        lateral.setPreferredSize(new Dimension(ANCHO_LATERAL, 0));
        lateral.add(arriba, BorderLayout.NORTH);
        lateral.add(crearChat(), BorderLayout.CENTER);
        lateral.add(abajo, BorderLayout.SOUTH);
        return lateral;
    }

    /** Tarjeta del chat de la partida: área de mensajes, campo y botón Enviar. */
    private Tarjeta crearChat() {
        areaChat.setEditable(false);
        areaChat.setLineWrap(true);
        areaChat.setWrapStyleWord(true);   // parte las líneas largas por palabras completas
        areaChat.setBackground(Tema.CAMPO);
        areaChat.setForeground(Tema.TEXTO);
        areaChat.setFont(Tema.NORMAL.deriveFont(13f));
        areaChat.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane desplazamiento = Tema.desplazamiento(areaChat);

        JPanel envio = new JPanel(new BorderLayout(8, 0));
        envio.setOpaque(false);
        envio.add(txtChat, BorderLayout.CENTER);
        envio.add(btnEnviar, BorderLayout.EAST);

        Tarjeta chat = new Tarjeta();
        chat.setLayout(new BorderLayout(0, 8));
        chat.add(Tema.encabezado("Chat de la partida"), BorderLayout.NORTH);
        chat.add(desplazamiento, BorderLayout.CENTER);
        chat.add(envio, BorderLayout.SOUTH);
        return chat;
    }

    /** Fila con un componente a la izquierda y otro a la derecha. */
    private static JPanel filaDosColumnas(JComponent izquierda, JComponent derecha) {
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.add(izquierda, BorderLayout.WEST);
        fila.add(derecha, BorderLayout.EAST);
        fila.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, fila.getPreferredSize().height));
        return fila;
    }

    /** Activa o desactiva un botón; desactivado se ve apagado. */
    private static void activar(JButton b, boolean activo, Color color) {
        b.setEnabled(activo);
        b.setBackground(activo ? color : Tema.BOTON_APAGADO);
    }

    private void mensaje(String texto) {
        lblMensaje.setText(html(texto));
    }

    /** Añade un aviso al chat (jugadas especiales, recuento, final): "[hh:mm] · texto". */
    private void anadirAviso(String texto) {
        anadirLinea("· " + texto);
    }

    private void anadirLinea(String linea) {
        if (areaChat.getDocument().getLength() > 0) {
            areaChat.append("\n");
        }
        areaChat.append("[" + LocalTime.now().format(HORA) + "] " + linea);
        areaChat.setCaretPosition(areaChat.getDocument().getLength());   // baja hasta el último mensaje
    }

    /** HTML con ancho fijo para que JLabel parta las líneas largas. */
    private static String html(String texto) {
        return "<html><div style='width:" + (ANCHO_LATERAL - 60) + "px'>" + texto + "</div></html>";
    }

    /** "ana (tú)", "ana (tú · IA)" o "ana": el nombre de quien juega con ese color. */
    private String textoJugador(Piedra color) {
        if (color != miColor) {
            return nombreDe(color);
        }
        return nombreDe(color) + (automatico ? " (tú · IA)" : " (tú)");
    }

    /** El nombre del jugador de ese color. */
    private String nombreDe(Piedra color) {
        return color == Piedra.NEGRA ? nombreNegras : nombreBlancas;
    }

    private static String nombre(Piedra color) {
        return switch (color) {
            case NEGRA -> "Negras";
            case BLANCA -> "Blancas";
            case VACIA -> "Nadie";
        };
    }

    private static String textoPuntos(double negras, double blancas) {
        return "Negras " + Protocol.formatearDecimal(negras) + "<br>Blancas " + Protocol.formatearDecimal(blancas);
    }

    /** "Por puntos", "Por abandono", "Por tiempo" o "Por desconexión". */
    private static String textoMotivo(String motivo) {
        return switch (motivo) {
            case Protocol.MOTIVO_PUNTOS -> "Por puntos";
            case Protocol.MOTIVO_ABANDONO -> "Por abandono";
            case Protocol.MOTIVO_TIEMPO -> "Por tiempo";
            default -> "Por desconexión";
        };
    }

    // Getters
    /** @return la copia local del reloj de la partida */
    Reloj getReloj() {
        return reloj;
    }

    /** Para los tests: pulsa Deshacer (pedir o conceder). */
    void pulsarBotonDeshacer() {
        btnDeshacer.doClick();
    }

    /** @return true si el botón Deshacer se puede pulsar */
    boolean isDeshacerActivo() {
        return btnDeshacer.isEnabled();
    }

    /** Para los tests: lo que se lee en el reloj de ese color. */
    String getTextoReloj(Piedra color) {
        return color == Piedra.NEGRA ? lblRelojNegras.getText() : lblRelojBlancas.getText();
    }

    /** @return true si juego en esta partida; false si solo la miro */
    public boolean esJugador() {
        return miColor != Piedra.VACIA;
    }

    /** @return la copia local del estado (para los tests: no modificarla desde fuera) */
    public GameState getEstado() {
        return estado;
    }

    /** @return con qué color juego, o VACIA si soy espectador */
    public Piedra getMiColor() {
        return miColor;
    }

    /** @return copia de las piedras marcadas como muertas */
    public Set<Point> getMuertas() {
        return Set.copyOf(muertas);
    }

    /** @return true si ese color ha aceptado el recuento actual */
    public boolean haAceptado(Piedra color) {
        return color == Piedra.NEGRA ? aceptaNegras : aceptaBlancas;
    }

    /** @return true si está jugando la IA */
    public boolean isAutomatico() {
        return automatico;
    }

    /** @return true si la IA está pensando ahora mismo (una jugada o las piedras muertas) */
    public boolean isIAPensando() {
        return ia.isPensando();
    }

    /** Para los tests: activa o desactiva el modo automático como si se marcara la casilla. */
    void setModoAutomatico(boolean activo) {
        setAutomatico(activo);
    }
}
