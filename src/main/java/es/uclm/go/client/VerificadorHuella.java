package es.uclm.go.client;

import es.uclm.go.common.protocol.Tls;

import javax.net.ssl.X509TrustManager;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

/**
 * Decide si nos fiamos del certificado que presenta el servidor durante el saludo TLS. Como
 * es autofirmado, no se mira quién lo firma sino su huella: la primera vez se recuerda y las
 * siguientes tiene que ser la misma (como SSH). Si no lo es, se corta el saludo y se apunta
 * la huella nueva para poder explicárselo al usuario.
 */
final class VerificadorHuella implements X509TrustManager {

    // Atributos
    private final String servidor;
    private final AlmacenHuellas almacen;
    private volatile String huella;            // la del certificado recibido (null hasta el saludo)
    private volatile String huellaAnterior;    // la recordada, si no coincide (null si todo bien)

    // Constructores
    /**
     * @param servidor "dirección:puerto" del servidor
     * @param almacen  dónde se recuerdan las huellas
     */
    VerificadorHuella(String servidor, AlmacenHuellas almacen) {
        this.servidor = servidor;
        this.almacen = almacen;
    }

    // Metodos
    @Override
    public void checkServerTrusted(X509Certificate[] cadena, String tipo) throws CertificateException {
        if (cadena == null || cadena.length == 0) {
            throw new CertificateException("El servidor no ha enviado su certificado.");
        }
        huella = Tls.huella(cadena[0]);
        String recordada = almacen.huella(servidor);
        if (recordada == null) {
            almacen.guardar(servidor, huella);   // primera vez: nos fiamos y lo recordamos
        } else if (!recordada.equals(huella)) {
            huellaAnterior = recordada;
            throw new CertificateException("La huella del certificado de " + servidor + " ha cambiado.");
        }
    }

    @Override
    public void checkClientTrusted(X509Certificate[] cadena, String tipo) throws CertificateException {
        throw new CertificateException("El cliente no comprueba certificados de clientes.");
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return new X509Certificate[0];
    }

    // Getters
    /** @return la huella del certificado recibido, o null si aún no ha llegado */
    String getHuella() {
        return huella;
    }

    /** @return la huella recordada si la recibida es otra; null si coincidían o era la primera vez */
    String getHuellaAnterior() {
        return huellaAnterior;
    }
}
