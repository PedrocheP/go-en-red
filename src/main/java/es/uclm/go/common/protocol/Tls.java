package es.uclm.go.common.protocol;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.util.HexFormat;

/**
 * Lo que el cliente y el servidor comparten sobre la conexión cifrada (TLS).
 * <p>
 * El servidor usa un certificado <b>autofirmado</b> (no hay una autoridad que lo avale), así
 * que el cliente no puede saber si es auténtico mirando quién lo firma. En su lugar, recuerda
 * la <b>huella</b> del certificado (un resumen SHA-256) la primera vez que se conecta a un
 * servidor y, en las siguientes, comprueba que no ha cambiado: es lo mismo que hace SSH. La
 * ventana del servidor enseña su huella para que se pueda comparar a mano.
 * <p>
 * El cifrado y el texto en claro van por el <b>mismo puerto</b>: el servidor mira el primer
 * byte que llega. Un saludo TLS empieza siempre por {@value #PRIMER_BYTE_TLS}; un cliente sin
 * cifrar empieza con la H de HELLO.
 */
public final class Tls {

    // Constantes
    /** La versión de TLS que hablan el cliente y el servidor (los dos son nuestros: la más nueva). */
    public static final String PROTOCOLO = "TLSv1.3";
    /** Primer byte de cualquier mensaje TLS de saludo (tipo de registro "handshake"). */
    public static final int PRIMER_BYTE_TLS = 0x16;

    // Constructores
    private Tls() {
    }

    // Metodos
    /**
     * @param certificado un certificado
     * @return su huella SHA-256, en hexadecimal y separada por dos puntos (AB:CD:...)
     * @throws IllegalArgumentException si el certificado no se puede codificar
     */
    public static String huella(Certificate certificado) {
        try {
            return huella(certificado.getEncoded());
        } catch (CertificateEncodingException e) {
            throw new IllegalArgumentException("Certificado no válido: " + e.getMessage(), e);
        }
    }

    /**
     * @param datos unos bytes (la codificación de un certificado)
     * @return su resumen SHA-256, en hexadecimal mayúscula y separado por dos puntos
     */
    public static String huella(byte[] datos) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256").digest(datos);
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(resumen);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Java no tiene SHA-256", e);   // siempre lo tiene
        }
    }

    /**
     * @param huella una huella completa
     * @return sus primeros bytes (AB:CD:EF:12), para enseñarla en poco espacio
     */
    public static String huellaCorta(String huella) {
        return huella.length() <= 11 ? huella : huella.substring(0, 11);
    }
}
