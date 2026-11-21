package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Tls;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * El PROXY protocol en el puerto del juego, con sockets de verdad: la IP de la cabecera es la que
 * cuenta para el límite de contraseñas incorrectas, en claro y con TLS, y nadie puede inventársela.
 */
class GoServerProxyTest {

    // Constantes
    private static final int ESPERA_MS = 3000;
    private static final String JUGADOR_A = "203.0.113.7";
    private static final String JUGADOR_B = "198.51.100.9";
    private static final String DOCKER = "172.18.0.2";

    // Atributos
    @TempDir
    static Path carpeta;
    private static CertificadoServidor certificado;
    private GoServer servidor;

    @BeforeAll
    static void crearCertificado() throws IOException {
        certificado = CertificadoServidor.cargarOCrear(carpeta.resolve("go.p12"), "prueba12");
    }

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    private void arrancar(boolean proxyProtocol, GoServer.ModoTls tls) throws IOException {
        arrancar(proxyProtocol, tls, SaludoWebSocket::esDelProxy);
    }

    /** @param esDelProxy qué direcciones cuentan como el proxy (en las pruebas todo llega de localhost) */
    private void arrancar(boolean proxyProtocol, GoServer.ModoTls tls, Predicate<InetAddress> esDelProxy)
            throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        servidor.setProxyProtocol(proxyProtocol);
        servidor.setEsDelProxy(esDelProxy);
        if (tls != GoServer.ModoTls.NO) {
            servidor.setTls(certificado, tls);
        }
        servidor.setEsperaSaludoMs(500);
        servidor.iniciar();
    }

    private static byte[] v1(String origen) {
        return CabeceraProxyTest.v1("PROXY TCP4 " + origen + " " + DOCKER + " 51234 5000\r\n");
    }

    private static byte[] v2(String origen) {
        return CabeceraProxyTest.v2(0x21, origen.indexOf(':') >= 0 ? 0x21 : 0x11,
                CabeceraProxyTest.direcciones(origen, origen.indexOf(':') >= 0 ? "fd00::2" : DOCKER, 40000, 5000));
    }

    /** Se conecta y manda esos bytes (la cabecera, o lo que sea) antes que nada. */
    private Socket conectar(byte[] antes) throws IOException {
        Socket s = new Socket("localhost", servidor.getPuerto());
        s.setSoTimeout(ESPERA_MS);
        OutputStream salida = s.getOutputStream();
        salida.write(antes);
        salida.flush();
        return s;
    }

    /** Se conecta con esa cabecera delante, en claro, y saluda. */
    private Linea enClaro(byte[] cabecera) throws IOException {
        Linea l = new Linea(conectar(cabecera));
        l.enviar("HELLO|" + Protocol.VERSION);
        return l;
    }

    /** Se conecta con esa cabecera delante y, detrás, cifra la conexión (como hace Funnel). */
    private Linea cifrada(byte[] cabecera) throws Exception {
        Socket enBruto = conectar(cabecera);
        SSLContext contexto = SSLContext.getInstance(Tls.PROTOCOLO);
        contexto.init(null, new TrustManager[]{new SoloEsteCertificado()}, null);
        SSLSocket s = (SSLSocket) contexto.getSocketFactory()
                .createSocket(enBruto, "localhost", servidor.getPuerto(), true);
        s.setSoTimeout(ESPERA_MS);
        s.startHandshake();
        Linea l = new Linea(s);
        l.enviar("HELLO|" + Protocol.VERSION);
        return l;
    }

    /** Agota las contraseñas incorrectas de una IP (la cuenta "ana" ya existe). */
    private static void fallarHastaElLimite(Linea l) throws IOException {
        for (int i = 0; i < Sala.INTENTOS_MAXIMOS; i++) {
            l.enviar("LOGIN|ana|mala");
            assertEquals("LOGIN_ERROR|La contraseña no es correcta.", l.esperar("LOGIN_"));
        }
        l.enviar("LOGIN|ana|mala");
        assertTrue(l.esperar("LOGIN_").contains("Demasiadas"));
    }

    private void crearCuenta(Linea l) throws IOException {
        l.enviar("LOGIN|ana|1234");
        assertEquals("LOGIN_OK|ana", l.esperar("LOGIN_"));
        l.enviar("BYE");
        assertTrue(l.cerrada());
    }

    @Test
    void elLimiteDeContrasenasVaPorLaIpQueDiceElProxy() throws IOException {
        arrancar(true, GoServer.ModoTls.NO);
        assertTrue(servidor.isProxyProtocol());
        try (Linea alta = enClaro(v1(JUGADOR_A))) {
            crearCuenta(alta);
        }
        try (Linea a = enClaro(v1(JUGADOR_A))) {
            fallarHastaElLimite(a);
        }
        // Desde la misma IP (aunque llegue con la otra versión de la cabecera), bloqueado
        try (Linea otraVezA = enClaro(v2(JUGADOR_A))) {
            otraVezA.enviar("LOGIN|ana|1234");
            assertTrue(otraVezA.esperar("LOGIN_").contains("Demasiadas"));
        }
        // Otro jugador, por el mismo proxy y desde la misma dirección local: no le afecta
        try (Linea b = enClaro(v2(JUGADOR_B))) {
            b.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", b.esperar("LOGIN_"));
        }
    }

    @Test
    void conTlsLaCabeceraVaDelanteDelSaludoCifrado() throws Exception {
        arrancar(true, GoServer.ModoTls.OBLIGATORIO);
        try (Linea alta = cifrada(v2("2001:db8::7"))) {
            crearCuenta(alta);
        }
        try (Linea a = cifrada(v2("2001:db8::7"))) {
            fallarHastaElLimite(a);
        }
        try (Linea b = cifrada(v1(JUGADOR_B))) {
            b.enviar("LOGIN|ana|1234");
            assertEquals("LOGIN_OK|ana", b.esperar("LOGIN_"));
        }
    }

    @Test
    void conTlsAdmitidoLaCabeceraValeIgualCifradaYEnClaro() throws Exception {
        arrancar(true, GoServer.ModoTls.ADMITIDO);
        try (Linea alta = enClaro(v1(JUGADOR_B))) {
            crearCuenta(alta);
        }
        try (Linea a = cifrada(v2(JUGADOR_A))) {
            fallarHastaElLimite(a);
        }
        try (Linea otraVezA = enClaro(v1(JUGADOR_A))) {
            otraVezA.enviar("LOGIN|ana|1234");
            assertTrue(otraVezA.esperar("LOGIN_").contains("Demasiadas"));
        }
    }

    @Test
    void conLaOpcionActivaSinCabeceraNoSeAtiende() throws Exception {
        arrancar(true, GoServer.ModoTls.ADMITIDO);
        try (Linea sinCabecera = new Linea(conectar(new byte[0]))) {
            sinCabecera.enviar("HELLO|" + Protocol.VERSION);
            assertTrue(sinCabecera.cerrada(), "un cliente en claro sin cabecera");
        }
        try (Socket tlsSinCabecera = conectar(new byte[]{0x16, 0x03, 0x01, 0x00, 0x05})) {
            assertEquals(-1, tlsSinCabecera.getInputStream().read(), "un saludo TLS sin cabecera");
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void unaCabeceraQueNoVieneDelProxyNoSeCreeAunqueSeaPerfecta() throws IOException {
        // Como si llegara de internet (o de la tailnet) sin pasar por el proxy
        arrancar(true, GoServer.ModoTls.ADMITIDO, direccion -> false);
        try (Linea falsa = enClaro(v1(JUGADOR_A))) {
            assertTrue(falsa.cerrada());
        }
        try (Socket falsa = conectar(v2(JUGADOR_A))) {
            assertTrue(cerradaSinRespuesta(falsa));
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void sinLaOpcionUnaCabeceraNoCambiaLaIp() throws IOException {
        arrancar(false, GoServer.ModoTls.NO);
        try (Linea alta = new Linea(conectar(new byte[0]))) {
            alta.enviar("HELLO|" + Protocol.VERSION);
            crearCuenta(alta);
        }
        // Quien se la inventa no consigue nada: es una línea que el protocolo no conoce
        try (Linea a = new Linea(conectar(v1(JUGADOR_A)))) {
            a.esperar("ERROR|");
        }
        try (Linea a = new Linea(conectar(new byte[0]))) {
            a.enviar("HELLO|" + Protocol.VERSION);
            fallarHastaElLimite(a);
        }
        // Con otra cabecera inventada, sigue contando la IP de verdad (127.0.0.1): bloqueado
        try (Linea b = new Linea(conectar(new byte[0]))) {
            b.enviar("HELLO|" + Protocol.VERSION);
            b.enviar("PROXY TCP4 " + JUGADOR_B + " " + DOCKER + " 1 2");
            b.esperar("ERROR|");
            b.enviar("LOGIN|ana|1234");
            assertTrue(b.esperar("LOGIN_").contains("Demasiadas"));
        }
    }

    @Test
    void laCabeceraMalFormadaCortadaOGrandeCierraLaConexion() throws IOException {
        arrancar(true, GoServer.ModoTls.ADMITIDO);
        byte[][] malas = {
            CabeceraProxyTest.v1("PROXY TCP4 evil.example " + DOCKER + " 1 2\r\n"),
            CabeceraProxyTest.v1("PROXY TCP4 " + JUGADOR_A + " " + DOCKER + " 1 2\n"),
            CabeceraProxyTest.v1("PROXY UNKNOWN " + "x".repeat(300)),
            CabeceraProxyTest.v2(0x21, 0x11, new byte[CabeceraProxy.LONGITUD_MAXIMA_V2 + 1]),
            CabeceraProxyTest.v2(0x21, 0x12, CabeceraProxyTest.direcciones(JUGADOR_A, DOCKER, 1, 2)),
        };
        for (byte[] mala : malas) {
            try (Socket s = conectar(mala)) {
                assertTrue(cerradaSinRespuesta(s));
            }
        }
        // Cortada: el proxy se va a media cabecera
        try (Socket s = conectar(CabeceraProxyTest.v1("PROXY TCP4 " + JUGADOR_A))) {
            s.shutdownOutput();
            assertTrue(cerradaSinRespuesta(s));
        }
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void laCabeceraTieneUnPlazoTotalAunqueLleguenBytesPocoAPoco() throws Exception {
        arrancar(true, GoServer.ModoTls.NO);   // plazo de 500 ms
        byte[] cabecera = v1(JUGADOR_A);
        try (Socket s = conectar(new byte[0])) {
            long inicio = System.nanoTime();
            boolean cortada = false;
            for (int i = 0; i < cabecera.length - 1 && !cortada; i++) {
                try {
                    s.getOutputStream().write(cabecera[i]);   // un byte cada 100 ms: nunca 500 ms de silencio
                    s.getOutputStream().flush();
                    Thread.sleep(100);
                } catch (IOException e) {
                    cortada = true;
                }
            }
            assertTrue(cerradaSinRespuesta(s));
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            assertTrue(ms < cabecera.length * 100L,
                    "la cierra a los 500 ms, sin esperar a toda la cabecera (" + ms + ")");
        }
    }

    /** @return si el servidor cierra la conexión sin enviar nada */
    private static boolean cerradaSinRespuesta(Socket s) {
        try {
            return s.getInputStream().read() == -1;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true;   // conexión reiniciada: también cerrada
        }
    }

    /** Un cliente de líneas sobre un socket ya preparado (en claro o cifrado). */
    private static final class Linea implements AutoCloseable {

        // Atributos
        private final Socket socket;
        private final BufferedReader entrada;
        private final PrintWriter salida;

        // Constructores
        private Linea(Socket socket) throws IOException {
            this.socket = socket;
            this.entrada = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.salida = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        // Metodos
        private void enviar(String linea) {
            salida.print(linea + "\n");
            salida.flush();
        }

        private String esperar(String prefijo) throws IOException {
            try {
                String linea;
                while ((linea = entrada.readLine()) != null) {
                    if (linea.startsWith(prefijo)) {
                        return linea;
                    }
                }
            } catch (SocketTimeoutException e) {
                throw new AssertionError("No ha llegado ninguna línea que empiece por " + prefijo);
            }
            throw new AssertionError("Se cerró la conexión esperando " + prefijo);
        }

        /** @return si el servidor cierra la conexión (descartando lo que quede por leer) */
        private boolean cerrada() {
            try {
                while (entrada.readLine() != null) {
                    // lo pendiente no importa
                }
                return true;
            } catch (SocketTimeoutException e) {
                return false;
            } catch (IOException e) {
                return true;
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    /** Solo se fía del certificado de este servidor (por su huella), como el cliente de verdad. */
    private static final class SoloEsteCertificado implements X509TrustManager {

        // Metodos
        @Override
        public void checkServerTrusted(X509Certificate[] cadena, String tipo) throws CertificateException {
            if (cadena.length == 0 || !Tls.huella(cadena[0]).equals(certificado.getHuella())) {
                throw new CertificateException("No es el certificado del servidor de la prueba.");
            }
        }

        @Override
        public void checkClientTrusted(X509Certificate[] cadena, String tipo) throws CertificateException {
            throw new CertificateException("No se usa.");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }}
