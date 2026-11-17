package es.uclm.go.docs;

import es.uclm.go.client.Conexion;
import es.uclm.go.client.gui.ClienteGo;
import es.uclm.go.client.gui.LoginFrame;
import es.uclm.go.client.gui.PantallaCliente;
import es.uclm.go.client.gui.PartidaRedFrame;
import es.uclm.go.client.gui.SalaFrame;
import es.uclm.go.common.gui.BoardPanel;
import es.uclm.go.common.gui.Preferencias;
import es.uclm.go.common.gui.RepeticionDialog;
import es.uclm.go.common.ia.IAMonteCarlo;
import es.uclm.go.common.ia.Patrones;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.ResumenPartida;
import es.uclm.go.server.datos.RepositorioMemoria;
import es.uclm.go.server.gui.ServidorFrame;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import javax.swing.JComponent;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Genera las capturas de la documentación (README y PDF de instrucciones) en {@code docs/img}.
 * No es un test: se ejecuta con {@code docs/capturas.sh}. Necesita entorno gráfico, pero no
 * enseña ninguna ventana: las crea sin mostrarlas, les pasa mensajes del protocolo como si
 * vinieran del servidor y las pinta en una imagen.
 * <p>
 * La partida de ejemplo la juega la IA Monte Carlo contra sí misma, con semilla fija y un
 * número fijo de simulaciones: sale siempre la misma.
 */
public final class CapturasDocumentacion {

    // Constantes
    private static final int TAMANO = 9;
    private static final double KOMI = 7.5;
    private static final long SEMILLA = 2026;
    private static final int SIMULACIONES = 20_000;
    private static final int JUGADAS_MAXIMAS = 110;
    /** Hasta qué jugada se enseña la partida en curso. */
    private static final int JUGADA_PARTIDA = 30;
    /** En qué jugada se enseña la repetición (ya analizada). */
    private static final int JUGADA_REPETICION = 40;
    /** Lo que se espera como mucho a que la IA analice la partida en la repetición. */
    private static final long ESPERA_ANALISIS_MS = 180_000;
    /** Lo que dura la animación de las piedras: se espera antes de pintar. */
    private static final long ESPERA_ANIMACION_MS = 600;
    private static final int LADO_GIF = 360;
    private static final int PAUSA_GIF_CS = 45;   // centésimas de segundo por fotograma
    private static final String NEGRAS = "ana";
    private static final String BLANCAS = "luis";

    // Atributos
    private final Path carpeta;
    private final List<Point> jugadas = new ArrayList<>();   // null = pase
    private GoServer servidor;
    private ClienteGo cliente;

    // Constructores
    private CapturasDocumentacion(Path carpeta) {
        this.carpeta = carpeta;
    }

    // Metodos
    /** @param args la carpeta de salida (por defecto, docs/img) */
    public static void main(String[] args) throws Exception {
        System.setProperty("go.sinSonido", "true");
        System.setProperty("go.nodoPreferencias", "es/uclm/go/capturas");   // no tocar las del usuario
        Path carpeta = Path.of(args.length > 0 ? args[0] : "docs/img");
        Files.createDirectories(carpeta);
        CapturasDocumentacion c = new CapturasDocumentacion(carpeta);
        try {
            c.jugarPartida();
            if (args.length > 1 && args[1].equals("gif")) {   // solo el GIF (para probarlo deprisa)
                c.gif();
                return;
            }
            c.arrancar();
            c.login();
            c.sala();
            c.partida();
            c.repeticion();
            c.servidor();
            c.gif();
        } finally {
            c.parar();
            System.exit(0);   // los temporizadores de Swing no dejarían terminar
        }   // los temporizadores de Swing no dejarían terminar
    }

    /** La IA juega contra sí misma hasta dos pases seguidos (o el máximo de jugadas). */
    private void jugarPartida() {
        IAMonteCarlo ia = new IAMonteCarlo(new Random(SEMILLA), SIMULACIONES, "Capturas", Patrones.aprendidos());
        GameState estado = new GameState(TAMANO, KOMI);
        while (estado.getFase() == GameState.Fase.JUGANDO && jugadas.size() < JUGADAS_MAXIMAS) {
            Optional<Point> p = ia.decidir(estado, 60_000);
            if (p.isPresent()) {
                GoRules.jugar(estado, estado.getTurno(), p.get());
            } else {
                GoRules.pasar(estado, estado.getTurno());
            }
            jugadas.add(p.orElse(null));
        }
        System.out.println("Partida de ejemplo: " + jugadas.size() + " jugadas");
    }

    /** Un servidor en memoria y un cliente conectado (las ventanas lo necesitan para construirse). */
    private void arrancar() throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.iniciar();
        Conexion conexion = Conexion.abrir("localhost", servidor.getPuerto());
        // La dirección y el puerto solo se muestran: los de un servidor de verdad en la red
        cliente = new ClienteGo(conexion, NEGRAS, "192.168.1.34", Protocol.PUERTO_POR_DEFECTO, new PantallaVacia());
    }

    private void parar() {
        if (cliente != null) {
            cliente.cerrar();
        }
        if (servidor != null) {
            servidor.detener();
        }
        try {
            java.util.prefs.Preferences.userRoot().node("es/uclm/go/capturas").removeNode();
        } catch (java.util.prefs.BackingStoreException e) {
            // no importa
        }
    }

    private void login() throws Exception {
        Preferencias.get().setServidor("192.168.1.34");
        Preferencias.get().setNombre(NEGRAS);
        Preferencias.get().setCifrada(true);
        LoginFrame[] v = new LoginFrame[1];
        enSwing(() -> v[0] = new LoginFrame());
        guardar(v[0], "login.png");
    }

    private void sala() throws Exception {
        SalaFrame[] v = new SalaFrame[1];
        enSwing(() -> {
            v[0] = new SalaFrame(cliente);
            for (String linea : List.of(
                    "STATS|23|14|8|1|1312",
                    "PLAYERS|ana,SALA;luis,SALA;marta,JUGANDO;pablo,JUGANDO;IA·Fácil,SALA;IA·Normal,SALA;"
                            + "IA·Difícil,JUGANDO;sergio,MIRANDO",
                    "GAMES|3,marta,pablo,19,JUGANDO,600,30,3,0;5,IA·Difícil,sergio,13,JUGANDO,0,0,0,2;"
                            + "7,luis,,9,ESPERANDO,300,20,3,0",
                    "RANKING|marta,31,22,1488;ana,23,14,1312;pablo,40,21,1270;luis,18,8,1205;sergio,7,2,1150",
                    "INFO|Bienvenida, ana.",
                    "CHAT|luis|¿Una de 9x9 con 5 minutos?",
                    "CHAT|ana|Vale, me uno",
                    "CHAT|marta|Suerte a los dos")) {
                v[0].recibir(Mensaje.parsear(linea));
            }
        });
        guardar(v[0], "sala.png");
    }

    private void partida() throws Exception {
        SalaFrame[] sala = new SalaFrame[1];
        PartidaRedFrame[] v = new PartidaRedFrame[1];
        enSwing(() -> {
            sala[0] = new SalaFrame(cliente);
            v[0] = new PartidaRedFrame(cliente, sala[0],
                    Mensaje.parsear("START|7|" + TAMANO + "|" + KOMI + "|" + NEGRAS + "|" + BLANCAS
                            + "|NEGRA|300|20|3|0"));
            GameState estado = new GameState(TAMANO, KOMI);
            for (int i = 0; i < JUGADA_PARTIDA && i < jugadas.size(); i++) {
                v[0].recibir(Mensaje.parsear(movimiento(estado, jugadas.get(i))));
            }
            v[0].recibir(Mensaje.parsear("CLOCK|" + estado.getTurno() + "|184000|3|184000|0|2|14000"));
            v[0].recibir(Mensaje.parsear("CHAT|luis|Buena jugada"));
            v[0].recibir(Mensaje.parsear("CHAT|ana|Gracias :)"));
        });
        Thread.sleep(ESPERA_ANIMACION_MS);
        guardar(v[0], "partida.png");
    }

    /** Aplica una jugada a la copia y devuelve el mensaje que enviaría el servidor. */
    private static String movimiento(GameState estado, Point p) {
        Piedra color = estado.getTurno();
        if (p == null) {
            GoRules.pasar(estado, color);
            return "PASSED|" + color;
        }
        GoRules.jugar(estado, color, p);
        return "MOVED|" + color + "|" + p.getX() + "|" + p.getY();
    }

    private void repeticion() throws Exception {
        List<Movimiento> movimientos = new ArrayList<>();
        GameState estado = new GameState(TAMANO, KOMI);
        for (int i = 0; i < jugadas.size(); i++) {
            Piedra color = estado.getTurno();
            Point p = jugadas.get(i);
            int antes = estado.getCapturas(color);
            movimiento(estado, p);
            movimientos.add(p == null ? Movimiento.pase(i + 1, color, 4000)
                    : Movimiento.colocar(i + 1, color, p, estado.getCapturas(color) - antes, 4000));
        }
        Repeticion r = new Repeticion(12, LocalDateTime.of(2026, 11, 14, 18, 30), TAMANO, KOMI, NEGRAS, BLANCAS,
                Piedra.NEGRA, Protocol.MOTIVO_PUNTOS, null, movimientos);
        RepeticionDialog[] v = new RepeticionDialog[1];
        enSwing(() -> {
            v[0] = new RepeticionDialog(null, r);
            v[0].analizar();
        });
        long limite = System.currentTimeMillis() + ESPERA_ANALISIS_MS;
        while (buscarBoton(v[0], "Análisis terminado") == null && System.currentTimeMillis() < limite) {
            Thread.sleep(500);
        }
        enSwing(() -> v[0].irA(Math.min(JUGADA_REPETICION, jugadas.size())));
        guardar(v[0], "repeticion.png");
    }

    private void servidor() throws Exception {
        GoServer ficticio = new GoServer(Protocol.PUERTO_POR_DEFECTO, new RepositorioMemoria());   // sin iniciar
        ServidorFrame[] v = new ServidorFrame[1];
        Map<String, String> conectados = new LinkedHashMap<>();
        for (String n : List.of("ana", "luis", "marta", "pablo", "sergio", "IA·Fácil", "IA·Normal", "IA·Difícil")) {
            conectados.put(n, n.equals("ana") || n.equals("luis") || n.startsWith("IA·N") || n.startsWith("IA·F")
                    ? Protocol.ESTADO_SALA : Protocol.ESTADO_JUGANDO);
        }
        GameState a = new GameState(TAMANO, KOMI);
        for (int i = 0; i < 40 && i < jugadas.size(); i++) {
            movimiento(a, jugadas.get(i));
        }
        GameState b = new GameState(TAMANO, KOMI);
        for (int i = 0; i < 18 && i < jugadas.size(); i++) {
            movimiento(b, jugadas.get(i));
        }
        List<ResumenPartida> partidas = List.of(
                new ResumenPartida(3, "marta", "pablo", TAMANO, a.getNumeroJugada(), Protocol.ESTADO_JUGANDO,
                        a.getTurno(), a),
                new ResumenPartida(5, "IA·Difícil", "sergio", TAMANO, b.getNumeroJugada(), Protocol.ESTADO_JUGANDO,
                        b.getTurno(), b));
        enSwing(() -> {
            v[0] = new ServidorFrame(ficticio);
            v[0].setEstado(true, true);
            v[0].salaCambiada(conectados, partidas);
            v[0].registrar("Servidor iniciado en el puerto 5000 (datos en MySQL)");
            v[0].registrar("3 bots residentes en la sala");
            v[0].registrar("marta ha entrado (desde 192.168.1.40)");
            v[0].registrar("pablo ha entrado (desde 192.168.1.52)");
            v[0].registrar("Partida 3 empieza: marta (negras) contra pablo (blancas), 9x9");
        });
        Thread.sleep(300);   // salaCambiada pinta con invokeLater
        enSwing(() -> buscarBoton(v[0], "Tableros").doClick());   // la vista con las partidas en directo
        guardar(v[0], "servidor.png");
    }

    /** La partida de ejemplo entera, jugada a jugada, en un GIF animado de solo el tablero. */
    private void gif() throws Exception {
        GameState estado = new GameState(TAMANO, KOMI);
        BoardPanel[] tablero = new BoardPanel[1];
        enSwing(() -> {
            tablero[0] = new BoardPanel(estado.copiar());
            tablero[0].setSize(LADO_GIF, LADO_GIF);
            tablero[0].setAnimar(false);
        });
        List<BufferedImage> fotogramas = new ArrayList<>();
        fotogramas.add(pintar(tablero[0]));
        for (Point p : jugadas) {
            movimiento(estado, p);
            GameState copia = estado.copiar();
            enSwing(() -> tablero[0].setEstado(copia));
            fotogramas.add(pintar(tablero[0]));
        }
        escribirGif(fotogramas, carpeta.resolve("partida.gif"));
        System.out.println("partida.gif: " + fotogramas.size() + " fotogramas");
    }

    // --- Pintar y guardar ---------------------------------------------------------------------

    /** Prepara la ventana sin mostrarla, la pinta y la guarda en PNG. */
    private void guardar(Window ventana, String fichero) throws Exception {
        enSwing(() -> {
            ventana.addNotify();   // crea sus recursos nativos sin enseñarla
            ventana.validate();
        });
        Thread.sleep(200);
        JComponent raiz = ((RootPaneContainer) ventana).getRootPane();
        BufferedImage imagen = pintar(raiz);
        ImageIO.write(imagen, "png", carpeta.resolve(fichero).toFile());
        System.out.println(fichero + ": " + imagen.getWidth() + "x" + imagen.getHeight());
        enSwing(ventana::dispose);
    }

    private static BufferedImage pintar(JComponent c) throws Exception {
        BufferedImage[] imagen = new BufferedImage[1];
        enSwing(() -> {
            c.doLayout();
            c.validate();
            BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            c.paint(g);
            g.dispose();
            imagen[0] = img;
        });
        return imagen[0];
    }

    /**
     * GIF animado que se repite, con una pausa más larga en el último fotograma. Salvo el
     * primero, cada fotograma solo lleva el rectángulo que cambia respecto al anterior (la
     * piedra nueva, la marca de la última jugada y las capturas): la madera no se repite.
     */
    private static void escribirGif(List<BufferedImage> fotogramas, Path fichero) throws IOException {
        ImageWriter escritor = ImageIO.getImageWritersByFormatName("gif").next();
        Files.deleteIfExists(fichero);
        try (ImageOutputStream salida = ImageIO.createImageOutputStream(fichero.toFile())) {
            escritor.setOutput(salida);
            escritor.prepareWriteSequence(null);
            for (int i = 0; i < fotogramas.size(); i++) {
                java.awt.Rectangle zona = i == 0
                        ? new java.awt.Rectangle(0, 0, fotogramas.get(0).getWidth(), fotogramas.get(0).getHeight())
                        : cambios(fotogramas.get(i - 1), fotogramas.get(i));
                BufferedImage f = fotogramas.get(i).getSubimage(zona.x, zona.y, zona.width, zona.height);
                ImageWriteParam param = escritor.getDefaultWriteParam();
                IIOMetadata meta = escritor.getDefaultImageMetadata(
                        ImageTypeSpecifier.createFromRenderedImage(f), param);
                String formato = meta.getNativeMetadataFormatName();
                IIOMetadataNode raiz = (IIOMetadataNode) meta.getAsTree(formato);
                IIOMetadataNode control = nodo(raiz, "GraphicControlExtension");
                control.setAttribute("disposalMethod", "doNotDispose");   // lo de debajo se queda
                IIOMetadataNode descriptor = nodo(raiz, "ImageDescriptor");
                descriptor.setAttribute("imageLeftPosition", String.valueOf(zona.x));
                descriptor.setAttribute("imageTopPosition", String.valueOf(zona.y));
                descriptor.setAttribute("imageWidth", String.valueOf(zona.width));
                descriptor.setAttribute("imageHeight", String.valueOf(zona.height));
                control.setAttribute("userInputFlag", "FALSE");
                control.setAttribute("transparentColorFlag", "FALSE");
                control.setAttribute("transparentColorIndex", "0");
                control.setAttribute("delayTime", String.valueOf(i == fotogramas.size() - 1 ? 400 : PAUSA_GIF_CS));
                if (i == 0) {
                    IIOMetadataNode extensiones = nodo(raiz, "ApplicationExtensions");
                    IIOMetadataNode bucle = new IIOMetadataNode("ApplicationExtension");
                    bucle.setAttribute("applicationID", "NETSCAPE");
                    bucle.setAttribute("authenticationCode", "2.0");
                    bucle.setUserObject(new byte[]{1, 0, 0});   // repetir siempre
                    extensiones.appendChild(bucle);
                }
                meta.setFromTree(formato, raiz);
                escritor.writeToSequence(new IIOImage(f, null, meta), param);
            }
            escritor.endWriteSequence();
        } finally {
            escritor.dispose();
        }
    }

    /** @return el rectángulo con los píxeles que cambian de una imagen a otra (1x1 si ninguno) */
    private static java.awt.Rectangle cambios(BufferedImage antes, BufferedImage despues) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
        for (int y = 0; y < despues.getHeight(); y++) {
            for (int x = 0; x < despues.getWidth(); x++) {
                if (antes.getRGB(x, y) != despues.getRGB(x, y)) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        return maxX < 0 ? new java.awt.Rectangle(0, 0, 1, 1)
                : new java.awt.Rectangle(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private static IIOMetadataNode nodo(IIOMetadataNode raiz, String nombre) {
        for (int i = 0; i < raiz.getLength(); i++) {
            if (raiz.item(i).getNodeName().equalsIgnoreCase(nombre)) {
                return (IIOMetadataNode) raiz.item(i);
            }
        }
        IIOMetadataNode nuevo = new IIOMetadataNode(nombre);
        raiz.appendChild(nuevo);
        return nuevo;
    }

    /** @return el botón de la ventana con ese texto, o null si no hay */
    private static javax.swing.AbstractButton buscarBoton(java.awt.Container c, String texto) {
        for (java.awt.Component hijo : c.getComponents()) {
            if (hijo instanceof javax.swing.AbstractButton b && texto.equals(b.getText())) {
                return b;
            }
            if (hijo instanceof java.awt.Container contenedor) {
                javax.swing.AbstractButton b = buscarBoton(contenedor, texto);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    private static void enSwing(Runnable r) throws InterruptedException, InvocationTargetException {
        SwingUtilities.invokeAndWait(r);
    }

    /** Pantalla que no hace nada: lo que conteste el servidor de verdad no cambia las capturas. */
    private static final class PantallaVacia implements PantallaCliente {
        @Override
        public void recibir(Mensaje mensaje) {
        }

        @Override
        public void conexionPerdida() {
        }
    }
}
