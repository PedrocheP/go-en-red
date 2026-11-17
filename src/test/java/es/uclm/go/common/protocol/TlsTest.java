package es.uclm.go.common.protocol;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TlsTest {

    @Test
    void laHuellaEsElSha256EnHexadecimalConDosPuntos() {
        // SHA-256("abc"), el ejemplo de la norma FIPS 180-2
        assertEquals("BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD",
                Tls.huella("abc".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void laHuellaCortaSonLosCuatroPrimerosBytes() {
        assertEquals("BA:78:16:BF", Tls.huellaCorta("BA:78:16:BF:8F:01:CF:EA"));
        assertEquals("AB", Tls.huellaCorta("AB"));
    }
}
