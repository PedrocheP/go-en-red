package es.uclm.go.common.gui;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.ReproductorPartida;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.common.protocol.Sgf;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.time.format.DateTimeFormatter;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicSliderUI;

/**
 * Ventana para ver de nuevo una partida terminada: tablero, botones para ir al principio,
 * atrás, adelante y al final, reproducción automática con tres velocidades, barra para saltar
 * a cualquier movimiento y atajos de teclado (← → Inicio Fin Espacio Esc).
 * La reconstrucción la hace ReproductorPartida con las reglas de siempre.
 * La usan el servidor (desde su historial) y el cliente (desde Mis partidas).
 */
public final class RepeticionDialog extends JDialog {

    // Constantes
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final String[] VELOCIDADES = {"Lenta", "Normal", "Rápida"};
    private static final int[] PAUSAS_MS = {1500, 800, 300};
    private static final int VELOCIDAD_INICIAL = 1;
    private static final int ICONO = 16;
    private static final int ANCHO_LATERAL = 300;
    /** Cuánto piensa la IA cada posición al analizar la partida. */
    private static final long TIEMPO_REVISION_MS = 400;

    // Atributos
    private final Repeticion repeticion;
    private final ReproductorPartida reproductor;
    private final BoardPanel tablero;
    private final Timer temporizador;
    private int posicion;              // movimientos aplicados: de 0 (vacío) a getTotal()
    private boolean moviendoBarra;     // true mientras el código mueve la barra (no es el usuario)

    private final JLabel lblNegras = Tema.texto("", Tema.NORMAL);
    private final JLabel lblBlancas = Tema.texto("", Tema.NORMAL);
    private final JLabel lblCapNegras = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblCapBlancas = Tema.texto("0", Tema.NORMAL);
    private final JLabel lblContador = Tema.texto("", Tema.TITULO);
    private final JLabel lblMovimiento = Tema.texto("", Tema.NORMAL);
    private final JLabel lblTiempo = Tema.texto("", Tema.NORMAL);
    private final JLabel lblResultado = Tema.texto("", Tema.NORMAL);

    private final JButton btnInicio = botonControl(Forma.INICIO, "Al principio (Inicio)");
    private final JButton btnAtras = botonControl(Forma.ATRAS, "Atrás (←)");
    private final JButton btnReproducir = botonControl(Forma.REPRODUCIR, "Reproducir / pausa (Espacio)");
    private final JButton btnAdelante = botonControl(Forma.ADELANTE, "Adelante (→)");
    private final JButton btnFinal = botonControl(Forma.FINAL, "Al final (Fin)");
    private final JSlider barra;
    private final JComboBox<String> cmbVelocidad = Tema.combo(new JComboBox<>(VELOCIDADES));

    // Análisis con la IA
    private final RevisorPartida revisor;
    private final es.uclm.go.common.ia.Analisis[] analisis;   // por posición; null si aún no se ha analizado
    private final GraficaProbabilidad grafica;
    private final BarraProbabilidad barraProbabilidad = new BarraProbabilidad();
    private final JLabel lblAnalisis = Tema.texto("", Tema.NORMAL.deriveFont(12f));
    private final JButton btnAnalizar = Tema.boton("Analizar con la IA", Tema.BOTON_VERDE);
    private final JButton btnSiguienteError = Tema.boton("Siguiente error", Tema.BOTON);
    private int errores;

    // Constructores
    /**
     * @param propietario la ventana sobre la que se abre
     * @param repeticion  la partida que se va a ver
     * @throws IllegalArgumentException si los movimientos guardados no se pueden reproducir
     */
    public RepeticionDialog(Window propietario, Repeticion repeticion) {
        super(propietario, repeticion.getId() > 0 ? "Repetición de la partida " + repeticion.getId() : "Repetición",
                Dialog.ModalityType.APPLICATION_MODAL);
        this.repeticion = repeticion;
        this.reproductor = new ReproductorPartida(repeticion.getTamano(), repeticion.getKomi(),
                repeticion.getHandicap(), repeticion.getMovimientos());
        this.tablero = new BoardPanel(reproductor.estadoEn(0));
        this.barra = new JSlider(0, reproductor.getTotal(), 0);
        this.temporizador = new Timer(PAUSAS_MS[VELOCIDAD_INICIAL], e -> pasoAutomatico());
        this.revisor = new RevisorPartida(reproductor, TIEMPO_REVISION_MS);
        this.analisis = new es.uclm.go.common.ia.Analisis[reproductor.getTotal() + 1];
        this.grafica = new GraficaProbabilidad(reproductor.getTotal());

        JPanel centro = new JPanel(new BorderLayout());
        centro.setBackground(Tema.FONDO);
        centro.setBorder(new EmptyBorder(0, 16, 0, 0));
        centro.add(tablero, BorderLayout.CENTER);

        JPanel raiz = new JPanel(new BorderLayout(0, 12));
        raiz.setBackground(Tema.FONDO);
        raiz.setBorder(new EmptyBorder(16, 0, 16, 0));
        raiz.add(crearCabecera(), BorderLayout.NORTH);
        raiz.add(centro, BorderLayout.CENTER);
        raiz.add(crearLateral(), BorderLayout.EAST);
        raiz.add(crearControles(), BorderLayout.SOUTH);
        setContentPane(raiz);

        prepararControles();
        prepararTeclado();
        irA(0);
        setSize(1060, 860);
        setMinimumSize(new Dimension(820, 640));
        setLocationRelativeTo(propietario);
    }

    // Metodos
    /**
     * Muestra la partida después de n movimientos.
     *
     * @param n de 0 (tablero vacío) a getTotal(); si se sale, se ajusta al límite
     */
    public void irA(int n) {
        int antes = posicion;
        posicion = Math.max(0, Math.min(n, reproductor.getTotal()));
        if (posicion == antes + 1) {   // un paso adelante: suena como una jugada
            Movimiento m = reproductor.getMovimiento(posicion);
            if (m.getTipo() == Movimiento.Tipo.JUGADA) {
                Sonidos.sonar(m.getCapturas() > 0 ? Sonidos.Efecto.CAPTURA : Sonidos.Efecto.PIEDRA);
            } else if (m.getTipo() == Movimiento.Tipo.PASE) {
                Sonidos.sonar(Sonidos.Efecto.PASE);
            }
        }
        GameState estado = reproductor.estadoEn(posicion);
        tablero.setEstado(estado);
        lblCapNegras.setText(String.valueOf(estado.getCapturas(Piedra.NEGRA)));
        lblCapBlancas.setText(String.valueOf(estado.getCapturas(Piedra.BLANCA)));
        lblContador.setText(posicion + " / " + reproductor.getTotal());
        describirMovimiento();
        moviendoBarra = true;
        barra.setValue(posicion);
        moviendoBarra = false;
        actualizarBotones();
        mostrarAnalisis();
    }

    /** Pide dónde guardar la partida y la escribe en SGF. */
    private void guardarSgf() {
        pausar();
        javax.swing.JFileChooser elegir = new javax.swing.JFileChooser();
        elegir.setDialogTitle("Guardar la partida en SGF");
        elegir.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Partidas de Go (*.sgf)", "sgf"));
        String nombre = "partida-" + (repeticion.getId() > 0 ? repeticion.getId() : "importada") + "-"
                + Textos.nombre(repeticion.getNegras()) + "-" + Textos.nombre(repeticion.getBlancas()) + ".sgf";
        elegir.setSelectedFile(new java.io.File(nombre.replaceAll("[^\\p{L}\\p{N}._-]", "_")));
        if (elegir.showSaveDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        java.io.File fichero = elegir.getSelectedFile();
        if (!fichero.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".sgf")) {
            fichero = new java.io.File(fichero.getParentFile(), fichero.getName() + ".sgf");
        }
        try {
            java.nio.file.Files.writeString(fichero.toPath(), Sgf.escribir(repeticion),
                    java.nio.charset.StandardCharsets.UTF_8);
            lblAnalisis.setText(html("Guardada en " + fichero.getName() + "."));
        } catch (java.io.IOException e) {
            Dialogo.avisar(this, "Guardar SGF", "No se ha podido guardar:\n" + e.getMessage());
        }
    }

    /**
     * Pide un fichero SGF y abre su repetición. Lo usan la sala del cliente y el servidor.
     *
     * @param padre la ventana sobre la que se abre
     */
    public static void abrirSgf(java.awt.Window padre) {
        javax.swing.JFileChooser elegir = new javax.swing.JFileChooser();
        elegir.setDialogTitle("Abrir una partida SGF");
        elegir.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Partidas de Go (*.sgf)", "sgf"));
        if (elegir.showOpenDialog(padre) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        Repeticion r;
        try {
            r = Sgf.leer(java.nio.file.Files.readString(elegir.getSelectedFile().toPath(),
                    java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | IllegalArgumentException e) {
            Dialogo.avisar(padre, "Abrir SGF", "No se puede abrir esa partida:\n" + e.getMessage());
            return;
        }
        new RepeticionDialog(padre, r).setVisible(true);
    }

    /** Empieza a analizar la partida entera con la IA; la gráfica se va rellenando. */
    public void analizar() {
        if (revisor.isAnalizando() || analisis[reproductor.getTotal()] != null) {
            return;
        }
        btnAnalizar.setEnabled(false);
        btnAnalizar.setBackground(Tema.BOTON_APAGADO);
        btnAnalizar.setText("Analizando…");
        revisor.empezar(this::posicionAnalizada, () -> {
            btnAnalizar.setText("Análisis terminado");
            lblAnalisis.setText(html(errores == 0 ? "La IA no ve errores graves."
                    : errores + (errores == 1 ? " error grave" : " errores graves") + " (puntos rojos)."));
        });
    }

    /** Ha llegado el análisis de la posición n: se pinta y, si no es la primera, se mira si fue un error. */
    private void posicionAnalizada(int n, es.uclm.go.common.ia.Analisis a) {
        analisis[n] = a;
        boolean esError = n > 0 && analisis[n - 1] != null && RevisorPartida.esError(reproductor.getMovimiento(n),
                analisis[n - 1].getProbabilidadNegras(), a.getProbabilidadNegras());
        if (esError) {
            errores++;
        }
        grafica.setDato(n, a.getProbabilidadNegras(), esError);
        lblAnalisis.setText(html("Analizando: " + (n + 1) + " de " + (reproductor.getTotal() + 1) + " posiciones…"));
        if (n == posicion) {
            mostrarAnalisis();
        }
    }

    /** Barra de la posición actual y la jugada que haría la IA en ella, si ya está analizada. */
    private void mostrarAnalisis() {
        grafica.setActual(posicion);
        es.uclm.go.common.ia.Analisis a = analisis[posicion];
        barraProbabilidad.setProbabilidadNegras(a == null ? -1 : a.getProbabilidadNegras());
        boolean seguia = posicion < reproductor.getTotal();
        tablero.setPista(a != null && seguia ? a.getMejor().orElse(null) : null);
        btnSiguienteError.setEnabled(siguienteError() >= 0);
        btnSiguienteError.setBackground(siguienteError() >= 0 ? Tema.BOTON : Tema.BOTON_APAGADO);
    }

    /** @return el primer error grave después de la posición actual, o -1 si no hay */
    private int siguienteError() {
        for (int n = posicion + 1; n <= reproductor.getTotal(); n++) {
            if (grafica.esError(n)) {
                return n;
            }
        }
        return -1;
    }

    /** Empieza la reproducción automática (si está al final, vuelve a empezar). */
    public void reproducir() {
        if (reproductor.getTotal() == 0) {
            return;
        }
        if (posicion == reproductor.getTotal()) {
            irA(0);
        }
        temporizador.start();
        btnReproducir.setIcon(new IconoControl(Forma.PAUSA));
    }

    /** Detiene la reproducción automática. */
    public void pausar() {
        temporizador.stop();
        btnReproducir.setIcon(new IconoControl(Forma.REPRODUCIR));
    }

    /** Al cerrar, se para el temporizador para que no siga despertando sin ventana. */
    @Override
    public void dispose() {
        temporizador.stop();
        revisor.cancelar();
        super.dispose();
    }

    /** Un tic del temporizador: avanza uno y, al llegar al final, se para. */
    private void pasoAutomatico() {
        irA(posicion + 1);
        if (posicion == reproductor.getTotal()) {
            pausar();
        }
    }

    private void alternarReproduccion() {
        if (temporizador.isRunning()) {
            pausar();
        } else {
            reproducir();
        }
    }

    /** Ir a mano a otro movimiento para la reproducción automática. */
    private void irAMano(int n) {
        pausar();
        irA(n);
    }

    /** Textos de la tarjeta "Movimiento": qué pasó en el último aplicado y cuánto tardó. */
    private void describirMovimiento() {
        if (posicion == 0) {
            lblMovimiento.setText(repeticion.getHandicap() == 0 ? "Tablero vacío. Empiezan las negras."
                    : repeticion.getHandicap() + " piedras de ventaja. Empiezan las blancas.");
            lblTiempo.setText(" ");
            return;
        }
        Movimiento m = reproductor.getMovimiento(posicion);
        String quien = Textos.color(m.getColor());
        String texto = switch (m.getTipo()) {
            case JUGADA -> quien + " en " + BoardPanel.nombreCasilla(m.getCasilla().orElseThrow(),
                    repeticion.getTamano()) + (m.getCapturas() > 0 ? "  ·  captura " + m.getCapturas() : "");
            case PASE -> quien + " pasan";
            case ABANDONO -> repeticion.getMotivo().equals(Protocol.MOTIVO_DESCONEXION)
                    ? quien + " se desconectan" : quien + " abandonan";
        };
        lblMovimiento.setText(texto);
        lblTiempo.setText("Pensó " + Textos.tiempo(m.getTiempoMs()));
    }

    /** Desactiva lo que no tiene sentido en la posición actual (atrás en el inicio, etc.). */
    private void actualizarBotones() {
        boolean alPrincipio = posicion == 0;
        boolean alFinal = posicion == reproductor.getTotal();
        activar(btnInicio, !alPrincipio);
        activar(btnAtras, !alPrincipio);
        activar(btnAdelante, !alFinal);
        activar(btnFinal, !alFinal);
        activar(btnReproducir, reproductor.getTotal() > 0);
    }

    /** Activa o desactiva un botón de control; desactivado se ve con el color apagado. */
    private static void activar(JButton b, boolean activo) {
        b.setEnabled(activo);
        b.setBackground(activo ? Tema.BOTON : Tema.BOTON_APAGADO);
    }

    /** Título con el número y los jugadores, y debajo fecha, tablero y komi. */
    private JPanel crearCabecera() {
        String nombre = repeticion.getId() > 0 ? "Partida " + repeticion.getId() : "Partida importada";
        JLabel titulo = Tema.texto(nombre + ":  "
                        + Textos.nombre(repeticion.getNegras()) + " contra " + Textos.nombre(repeticion.getBlancas()),
                Tema.TITULO);
        JLabel detalle = Tema.texto(FECHA.format(repeticion.getFecha()) + "  ·  " + repeticion.getTamano() + "x"
                + repeticion.getTamano() + "  ·  komi " + Protocol.formatearDecimal(repeticion.getKomi())
                + "  ·  " + reproductor.getTotal() + " movimientos", Tema.NORMAL);
        detalle.setForeground(Tema.TEXTO_SUAVE);
        JPanel cabecera = new JPanel();
        cabecera.setLayout(new BoxLayout(cabecera, BoxLayout.Y_AXIS));
        cabecera.setOpaque(false);
        cabecera.setBorder(new EmptyBorder(0, 16, 0, 16));
        cabecera.add(titulo);
        cabecera.add(detalle);
        return cabecera;
    }

    /** Columna derecha: jugadores y capturas, movimiento actual, resultado y ayuda de teclado. */
    private JPanel crearLateral() {
        Piedra ganador = repeticion.getGanador();
        lblNegras.setText(Textos.nombre(repeticion.getNegras()));
        lblBlancas.setText(Textos.nombre(repeticion.getBlancas()));
        lblNegras.setIcon(new IconoPiedra(Piedra.NEGRA, ICONO));
        lblBlancas.setIcon(new IconoPiedra(Piedra.BLANCA, ICONO));
        lblNegras.setIconTextGap(8);
        lblBlancas.setIconTextGap(8);
        resaltarGanador(lblNegras, ganador == Piedra.NEGRA);
        resaltarGanador(lblBlancas, ganador == Piedra.BLANCA);

        Tarjeta jugadores = new Tarjeta();
        jugadores.add(fila(Tema.encabezado("Jugadores"), Tema.encabezado("Capturas")));
        jugadores.add(Box.createVerticalStrut(6));
        jugadores.add(fila(lblNegras, lblCapNegras));
        jugadores.add(Box.createVerticalStrut(4));
        jugadores.add(fila(lblBlancas, lblCapBlancas));

        lblTiempo.setForeground(Tema.TEXTO_SUAVE);
        Tarjeta movimiento = tarjeta("Movimiento", lblContador, lblMovimiento, lblTiempo);

        String ganadorNombre = ganador == Piedra.NEGRA ? repeticion.getNegras() : repeticion.getBlancas();
        lblResultado.setText(html(Textos.resultado(ganador, Textos.nombre(ganadorNombre), repeticion.getMotivo(),
                repeticion.getPuntos().orElse(null))));
        Tarjeta resultado = tarjeta("Resultado", lblResultado);

        lblAnalisis.setForeground(Tema.TEXTO_SUAVE);
        lblAnalisis.setText(html("La IA estima quién iba ganando tras cada jugada y marca los errores graves. "
                + "El anillo verde es lo que habría jugado ella."));
        btnAnalizar.addActionListener(e -> analizar());
        btnSiguienteError.addActionListener(e -> {
            int n = siguienteError();
            if (n >= 0) {
                irAMano(n);
            }
        });
        grafica.setAlElegir(this::irAMano);
        JPanel botonesAnalisis = new JPanel(new java.awt.GridLayout(0, 1, 0, 6));
        botonesAnalisis.setOpaque(false);
        botonesAnalisis.add(btnAnalizar);
        botonesAnalisis.add(btnSiguienteError);
        Tarjeta analisisIA = tarjeta("Análisis", barraProbabilidad, grafica, lblAnalisis, botonesAnalisis);

        JLabel ayuda = Tema.texto(html("← →  movimiento a movimiento<br>Inicio / Fin  ir al principio o al final"
                + "<br>Espacio  reproducir o pausar<br>Esc  cerrar"), Tema.NORMAL.deriveFont(12f));
        ayuda.setForeground(Tema.TEXTO_SUAVE);
        Tarjeta teclado = tarjeta("Teclado", ayuda);

        JPanel lateral = new JPanel();
        lateral.setLayout(new BoxLayout(lateral, BoxLayout.Y_AXIS));
        lateral.setBackground(Tema.FONDO);
        lateral.setBorder(new EmptyBorder(0, 16, 0, 16));
        lateral.setPreferredSize(new Dimension(ANCHO_LATERAL, 0));
        for (JComponent c : new JComponent[] {jugadores, movimiento, resultado, analisisIA, teclado}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
            lateral.add(c);
            lateral.add(Box.createVerticalStrut(10));
        }
        lateral.add(Box.createVerticalGlue());
        return lateral;
    }

    /** Barra inferior: botones de control, barra de movimientos, velocidad y Cerrar. */
    private JPanel crearControles() {
        JPanel botones = new JPanel(new GridLayout(1, 0, 6, 0));
        botones.setOpaque(false);
        for (JButton b : new JButton[] {btnInicio, btnAtras, btnReproducir, btnAdelante, btnFinal}) {
            botones.add(b);
        }

        JLabel lblVelocidad = Tema.texto("Velocidad", Tema.NORMAL);
        lblVelocidad.setForeground(Tema.TEXTO_SUAVE);
        JButton btnGuardar = Tema.boton("Guardar SGF", Tema.BOTON);
        btnGuardar.setFocusable(false);
        btnGuardar.setToolTipText("Guarda la partida en un fichero SGF, que abren todos los programas de Go");
        btnGuardar.addActionListener(e -> guardarSgf());
        JButton btnCerrar = Tema.boton("Cerrar", Tema.BOTON);
        btnCerrar.setFocusable(false);
        btnCerrar.addActionListener(e -> dispose());
        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        derecha.setOpaque(false);
        derecha.add(lblVelocidad);
        derecha.add(cmbVelocidad);
        derecha.add(btnGuardar);
        derecha.add(btnCerrar);

        JPanel controles = new JPanel(new BorderLayout(14, 0));
        controles.setOpaque(false);
        controles.setBorder(new EmptyBorder(0, 16, 0, 16));
        controles.add(botones, BorderLayout.WEST);
        controles.add(barra, BorderLayout.CENTER);
        controles.add(derecha, BorderLayout.EAST);
        return controles;
    }

    /** Acciones de los botones, de la barra y del desplegable de velocidad. */
    private void prepararControles() {
        btnInicio.addActionListener(e -> irAMano(0));
        btnAtras.addActionListener(e -> irAMano(posicion - 1));
        btnReproducir.addActionListener(e -> alternarReproduccion());
        btnAdelante.addActionListener(e -> irAMano(posicion + 1));
        btnFinal.addActionListener(e -> irAMano(reproductor.getTotal()));

        barra.setUI(new BarraMovimientos(barra));
        barra.setOpaque(false);
        barra.setFocusable(false);   // si tuviera el foco, se quedaría con las flechas del teclado
        barra.addChangeListener(e -> {
            if (!moviendoBarra) {
                irAMano(barra.getValue());
            }
        });

        cmbVelocidad.setSelectedIndex(VELOCIDAD_INICIAL);
        cmbVelocidad.setFocusable(false);
        cmbVelocidad.addActionListener(e -> {
            temporizador.setDelay(PAUSAS_MS[cmbVelocidad.getSelectedIndex()]);
            temporizador.setInitialDelay(PAUSAS_MS[cmbVelocidad.getSelectedIndex()]);
        });
    }

    /** Atajos de teclado que funcionan esté donde esté el foco dentro de la ventana. */
    private void prepararTeclado() {
        InputMap teclas = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        atajo(teclas, KeyEvent.VK_LEFT, "atras", () -> irAMano(posicion - 1));
        atajo(teclas, KeyEvent.VK_RIGHT, "adelante", () -> irAMano(posicion + 1));
        atajo(teclas, KeyEvent.VK_HOME, "inicio", () -> irAMano(0));
        atajo(teclas, KeyEvent.VK_END, "final", () -> irAMano(reproductor.getTotal()));
        atajo(teclas, KeyEvent.VK_SPACE, "reproducir", this::alternarReproduccion);
        atajo(teclas, KeyEvent.VK_ESCAPE, "cerrar", this::dispose);
    }

    /** Asocia una tecla a una acción: la tecla va al InputMap con un nombre y el nombre al ActionMap. */
    private void atajo(InputMap teclas, int tecla, String nombre, Runnable accion) {
        teclas.put(KeyStroke.getKeyStroke(tecla, 0), nombre);
        getRootPane().getActionMap().put(nombre, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                accion.run();
            }
        });
    }

    /** Botón cuadrado con un icono de control dibujado (sin texto). */
    private static JButton botonControl(Forma forma, String ayuda) {
        JButton b = Tema.boton("", Tema.BOTON);
        b.setIcon(new IconoControl(forma));
        b.setDisabledIcon(new IconoControl(forma, Tema.BOTON_APAGADO.brighter()));
        b.setToolTipText(ayuda);
        b.setFocusable(false);   // así Espacio no "pulsa" el último botón usado
        return b;
    }

    /** El nombre del ganador va en verde y en negrita. */
    private static void resaltarGanador(JLabel etiqueta, boolean gana) {
        if (gana) {
            etiqueta.setForeground(Tema.OK);
            etiqueta.setFont(etiqueta.getFont().deriveFont(Font.BOLD));
        }
    }

    /** Tarjeta con un encabezado y debajo los componentes, uno por línea. */
    private static Tarjeta tarjeta(String titulo, JComponent... contenido) {
        Tarjeta t = new Tarjeta();
        t.add(alinear(Tema.encabezado(titulo)));
        for (JComponent c : contenido) {
            t.add(Box.createVerticalStrut(6));
            t.add(alinear(c));
        }
        return t;
    }

    /** Fila con un componente a la izquierda y otro a la derecha. */
    private static JPanel fila(JComponent izquierda, JComponent derecha) {
        JPanel fila = new JPanel(new BorderLayout());
        fila.setOpaque(false);
        fila.add(izquierda, BorderLayout.WEST);
        fila.add(derecha, BorderLayout.EAST);
        return alinear(fila);
    }

    private static <T extends JComponent> T alinear(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /**
     * HTML con ancho fijo para que JLabel parta las líneas largas. El HTML de Swing agranda los
     * "px" del CSS un 33 % (los toma como puntos), por eso se pide 3/4 del ancho que hay.
     */
    private static String html(String texto) {
        return "<html><div style='width:" + (ANCHO_LATERAL - 70) * 3 / 4 + "px'>" + texto + "</div></html>";
    }

    // Getters
    /** @return cuántos movimientos se están mostrando (para los tests) */
    int getPosicion() {
        return posicion;
    }

    /** @return el texto del movimiento actual (para los tests) */
    String getTextoMovimiento() {
        return lblMovimiento.getText();
    }

    /** @return la gráfica de probabilidad (para los tests) */
    GraficaProbabilidad getGrafica() {
        return grafica;
    }

    /** @return true si está en reproducción automática (para los tests) */
    boolean estaReproduciendo() {
        return temporizador.isRunning();
    }

    /** @return el estado que se está dibujando (para los tests) */
    GameState getEstadoMostrado() {
        return tablero.getEstado();
    }

    // Clases auxiliares
    /** Los dibujos de los botones de control. */
    private enum Forma {
        INICIO, ATRAS, REPRODUCIR, PAUSA, ADELANTE, FINAL
    }

    /** Icono dibujado con Java2D: triángulos y barras, del color del texto del tema. */
    private static final class IconoControl implements Icon {

        // Atributos
        private final Forma forma;
        private final Color color;

        // Constructores
        private IconoControl(Forma forma) {
            this(forma, Tema.TEXTO);
        }

        private IconoControl(Forma forma, Color color) {
            this.forma = forma;
            this.color = color;
        }

        // Metodos
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.translate(x, y);
            int s = ICONO;
            int barra = 3;
            switch (forma) {
                case REPRODUCIR -> g2.fill(triangulo(3, 1, s - 2, s, true));
                case PAUSA -> {
                    g2.fillRect(3, 2, 4, s - 4);
                    g2.fillRect(s - 7, 2, 4, s - 4);
                }
                case ADELANTE -> {
                    g2.fill(triangulo(1, 2, s / 2 + 1, s - 2, true));
                    g2.fill(triangulo(s / 2, 2, s - 1, s - 2, true));
                }
                case ATRAS -> {
                    g2.fill(triangulo(1, 2, s / 2 + 1, s - 2, false));
                    g2.fill(triangulo(s / 2, 2, s - 1, s - 2, false));
                }
                case INICIO -> {
                    g2.fillRect(2, 2, barra, s - 4);
                    g2.fill(triangulo(2 + barra, 2, s - 2, s - 2, false));
                }
                case FINAL -> {
                    g2.fill(triangulo(2, 2, s - 2 - barra, s - 2, true));
                    g2.fillRect(s - 2 - barra, 2, barra, s - 4);
                }
            }
            g2.dispose();
        }

        /** Triángulo dentro del rectángulo (x1, y1)-(x2, y2), con la punta a la derecha o a la izquierda. */
        private static Polygon triangulo(int x1, int y1, int x2, int y2, boolean haciaDerecha) {
            int medio = y1 + (y2 - y1) / 2;
            if (haciaDerecha) {
                return new Polygon(new int[] {x1, x2, x1}, new int[] {y1, medio, y2}, 3);
            }
            return new Polygon(new int[] {x2, x1, x2}, new int[] {y1, medio, y2}, 3);
        }

        @Override
        public int getIconWidth() {
            return ICONO;
        }

        @Override
        public int getIconHeight() {
            return ICONO;
        }
    }

    /**
     * Aspecto de la barra de movimientos con los colores del tema: carril oscuro redondeado,
     * la parte ya vista rellena y un círculo claro para arrastrar.
     */
    private static final class BarraMovimientos extends BasicSliderUI {

        // Constantes
        private static final int GROSOR = 6;
        private static final int TIRADOR = 16;

        // Constructores
        private BarraMovimientos(JSlider barra) {
            super(barra);
        }

        // Metodos
        @Override
        protected Dimension getThumbSize() {
            return new Dimension(TIRADOR, TIRADOR);
        }

        @Override
        public void paintTrack(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Rectangle carril = trackRect;
            int y = carril.y + (carril.height - GROSOR) / 2;
            g2.setColor(Tema.CAMPO);
            g2.fillRoundRect(carril.x, y, carril.width, GROSOR, GROSOR, GROSOR);
            int hasta = thumbRect.x + thumbRect.width / 2;
            g2.setColor(Tema.SELECCION);
            g2.fillRoundRect(carril.x, y, Math.max(GROSOR, hasta - carril.x), GROSOR, GROSOR, GROSOR);
            g2.dispose();
        }

        @Override
        public void paintThumb(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Rectangle t = thumbRect;
            int d = TIRADOR - 2;
            int x = t.x + (t.width - d) / 2;
            int y = t.y + (t.height - d) / 2;
            g2.setColor(Tema.TEXTO);
            g2.fillOval(x, y, d, d);
            g2.setColor(Tema.BORDE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawOval(x, y, d, d);
            g2.dispose();
        }

        @Override
        public void paintFocus(Graphics g) {
            // sin el recuadro punteado de Swing
        }
    }
}
