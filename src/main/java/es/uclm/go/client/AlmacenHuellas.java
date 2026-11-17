package es.uclm.go.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dónde recuerda el cliente la huella del certificado de cada servidor con el que se ha
 * conectado cifrando (ver {@link es.uclm.go.common.protocol.Tls}). El programa las guarda en
 * las preferencias; los tests, en memoria.
 */
public interface AlmacenHuellas {

    // Metodos
    /**
     * @param servidor "dirección:puerto" del servidor
     * @return la huella recordada, o null si nunca nos hemos conectado a él cifrando
     */
    String huella(String servidor);

    /**
     * Recuerda (o sustituye) la huella de un servidor.
     *
     * @param servidor "dirección:puerto" del servidor
     * @param huella   la huella de su certificado
     */
    void guardar(String servidor, String huella);

    /** @return un almacén que solo dura mientras dura el programa (para los tests) */
    static AlmacenHuellas enMemoria() {
        Map<String, String> huellas = new ConcurrentHashMap<>();
        return new AlmacenHuellas() {
            @Override
            public String huella(String servidor) {
                return huellas.get(servidor);
            }

            @Override
            public void guardar(String servidor, String huella) {
                huellas.put(servidor, huella);
            }
        };
    }
}
