package es.uclm.go.server;

import es.uclm.go.common.protocol.Tls;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * El certificado con el que el servidor cifra las conexiones (TLS). Se guarda en un almacén
 * PKCS12 (por defecto {@value #ALMACEN_POR_DEFECTO}, en la carpeta desde la que se arranca) y,
 * si no existe, se crea la primera vez con {@code keytool}, la herramienta de certificados que
 * trae Java: un par de claves de curva elíptica y un certificado autofirmado válido 10 años.
 * <p>
 * Hay que conservar el fichero: si se borra, se crea otro con una huella distinta y los
 * clientes que ya se habían conectado avisan de que el certificado ha cambiado.
 */
public final class CertificadoServidor {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(CertificadoServidor.class);
    /** El almacén que se usa si no se indica otro. */
    public static final String ALMACEN_POR_DEFECTO = "go-servidor.p12";
    /** La contraseña del almacén si no se indica otra (lo protege el permiso del fichero, no ella). */
    public static final String CONTRASENA_POR_DEFECTO = "go-en-red";
    private static final String ALIAS = "go";
    private static final String NOMBRE_CERTIFICADO = "CN=Go en red, O=UCLM";
    private static final int DIAS_VALIDEZ = 3650;
    private static final long ESPERA_KEYTOOL_S = 60;

    // Atributos
    private final Path almacen;
    private final SSLContext contexto;
    private final String huella;
    private final boolean recienCreado;

    // Constructores
    private CertificadoServidor(Path almacen, SSLContext contexto, String huella, boolean recienCreado) {
        this.almacen = almacen;
        this.contexto = contexto;
        this.huella = huella;
        this.recienCreado = recienCreado;
    }

    // Metodos
    /**
     * Carga el certificado del almacén o, si el fichero no existe, lo crea antes. Crearlo tarda
     * un par de segundos: no hay que llamarlo desde el hilo de Swing.
     *
     * @param almacen    el fichero PKCS12
     * @param contrasena su contraseña
     * @return el certificado listo para cifrar
     * @throws IOException si no se puede crear o leer el almacén (o la contraseña no es la suya)
     */
    public static CertificadoServidor cargarOCrear(Path almacen, String contrasena) throws IOException {
        boolean crear = !Files.exists(almacen);
        if (crear) {
            crear(almacen, contrasena);
        }
        KeyStore ks;
        try (InputStream entrada = Files.newInputStream(almacen)) {
            ks = KeyStore.getInstance("PKCS12");
            ks.load(entrada, contrasena.toCharArray());
        } catch (GeneralSecurityException | IOException e) {
            // KeyStore.load lanza IOException también cuando la contraseña no es la buena
            throw new IOException("No se puede leer " + almacen + " (¿contraseña equivocada?): "
                    + e.getMessage(), e);
        }
        try {
            Certificate certificado = ks.getCertificate(ALIAS);
            if (certificado == null) {
                throw new IOException(almacen + " no tiene el certificado \"" + ALIAS + "\".");
            }
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, contrasena.toCharArray());
            SSLContext contexto = SSLContext.getInstance(Tls.PROTOCOLO);
            contexto.init(kmf.getKeyManagers(), null, null);
            return new CertificadoServidor(almacen, contexto, Tls.huella(certificado), crear);
        } catch (GeneralSecurityException e) {
            throw new IOException("No se puede usar el certificado de " + almacen + ": " + e.getMessage(), e);
        }
    }

    /**
     * Prepara el cifrado del servidor según la configuración: carga o crea el certificado y se
     * lo da al servidor. Sin TLS no hace nada.
     *
     * @param servidor el servidor, todavía sin iniciar
     * @param config   la configuración
     * @return el certificado, o null si la configuración no pide TLS
     * @throws IOException si no se puede crear o leer el certificado
     */
    public static CertificadoServidor prepararTls(GoServer servidor, ConfiguracionServidor config) throws IOException {
        if (config.getModoTls() == GoServer.ModoTls.NO) {
            return null;
        }
        CertificadoServidor certificado = cargarOCrear(Path.of(config.getAlmacenTls()), config.getContrasenaTls());
        servidor.setTls(certificado, config.getModoTls());
        LOG.info("TLS {}: certificado {}{}, huella SHA-256 {}",
                config.getModoTls() == GoServer.ModoTls.OBLIGATORIO ? "obligatorio" : "admitido",
                certificado.getAlmacen(), certificado.isRecienCreado() ? " (recién creado)" : "",
                certificado.getHuella());
        return certificado;
    }

    /** Crea el almacén con keytool (un programa aparte que viene con Java). */
    private static void crear(Path almacen, String contrasena) throws IOException {
        Path carpeta = almacen.toAbsolutePath().getParent();
        if (carpeta != null) {
            Files.createDirectories(carpeta);
        }
        String ejecutable = System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool";
        Path keytool = Path.of(System.getProperty("java.home"), "bin", ejecutable);
        List<String> orden = List.of(keytool.toString(), "-genkeypair", "-noprompt",
                "-alias", ALIAS, "-keyalg", "EC", "-groupname", "secp256r1", "-sigalg", "SHA256withECDSA",
                "-validity", String.valueOf(DIAS_VALIDEZ), "-dname", NOMBRE_CERTIFICADO,
                "-storetype", "PKCS12", "-keystore", almacen.toString(),
                "-storepass", contrasena, "-keypass", contrasena);
        LOG.info("Creando el certificado del servidor en {}", almacen);
        Process proceso = new ProcessBuilder(orden).redirectErrorStream(true).start();
        try {
            String salida = new String(proceso.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!proceso.waitFor(ESPERA_KEYTOOL_S, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                throw new IOException("keytool no ha terminado a tiempo");
            }
            if (proceso.exitValue() != 0 || !Files.exists(almacen)) {
                throw new IOException("keytool no ha podido crear el certificado: " + salida.strip());
            }
            soloParaElPropietario(almacen);
        } catch (InterruptedException e) {
            proceso.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrumpido mientras se creaba el certificado", e);
        }
    }

    /** Lleva la clave privada: en Linux y Mac, que solo lo pueda leer quien arranca el servidor. */
    private static void soloParaElPropietario(Path almacen) throws IOException {
        if (Files.getFileStore(almacen).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(almacen, PosixFilePermissions.fromString("rw-------"));
        }
    }

    // Getters
    /** @return el contexto TLS con la clave del servidor */
    public SSLContext getContexto() {
        return contexto;
    }

    /** @return la huella SHA-256 del certificado (la que ven los clientes) */
    public String getHuella() {
        return huella;
    }

    public Path getAlmacen() {
        return almacen;
    }

    /** @return true si el almacén no existía y se acaba de crear */
    public boolean isRecienCreado() {
        return recienCreado;
    }
}
