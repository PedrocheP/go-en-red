package es.uclm.go.common.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RelojTest {

    // Atributos
    /** La hora falsa: los tests la adelantan a mano en lugar de esperar. */
    private long ahora = 1_000_000;

    private Reloj reloj(int principalS, int byoyomiS, int periodos) {
        return new Reloj(new ControlTiempo(principalS, byoyomiS, periodos), () -> ahora);
    }

    private void pasan(long ms) {
        ahora += ms;
    }

    @Test
    void alCrearloEstaParadoYLosDosTienenTodoElTiempo() {
        Reloj r = reloj(600, 30, 3);

        assertEquals(Piedra.VACIA, r.getEnMarcha());
        pasan(5000);   // parado: no gasta nadie
        for (Piedra color : new Piedra[] {Piedra.NEGRA, Piedra.BLANCA}) {
            assertEquals(600_000, r.getRestanteMs(color));
            assertEquals(3, r.getPeriodos(color));
            assertFalse(r.estaEnByoyomi(color));
            assertFalse(r.haCaido(color));
        }
        assertEquals(-1, r.msHastaCaer());
    }

    @Test
    void soloGastaQuienTieneElTurnoYAlPulsarCambia() {
        Reloj r = reloj(600, 0, 0);
        r.arrancar(Piedra.NEGRA);

        pasan(10_000);
        assertEquals(590_000, r.getRestanteMs(Piedra.NEGRA));   // se ve bajar sin pulsar
        assertEquals(600_000, r.getRestanteMs(Piedra.BLANCA));

        assertTrue(r.pulsar());
        assertEquals(Piedra.BLANCA, r.getEnMarcha());
        pasan(4_000);
        assertEquals(590_000, r.getRestanteMs(Piedra.NEGRA));
        assertEquals(596_000, r.getRestanteMs(Piedra.BLANCA));
    }

    @Test
    void sinByoyomiSeCaeAlAcabarElTiempoPrincipal() {
        Reloj r = reloj(60, 0, 0);
        r.arrancar(Piedra.NEGRA);

        pasan(59_999);
        assertFalse(r.haCaido(Piedra.NEGRA));
        assertEquals(1, r.msHastaCaer());

        pasan(1);
        assertTrue(r.haCaido(Piedra.NEGRA));
        assertEquals(0, r.msHastaCaer());
        assertFalse(r.haCaido(Piedra.BLANCA));
        assertFalse(r.pulsar());                       // la jugada llega tarde
        assertEquals(Piedra.VACIA, r.getEnMarcha());   // y el reloj se queda parado
        assertTrue(r.haCaido(Piedra.NEGRA));
    }

    @Test
    void enByoyomiJugarDentroDelPeriodoNoLoGasta() {
        Reloj r = reloj(60, 30, 3);
        r.arrancar(Piedra.NEGRA);

        pasan(70_000);   // el minuto entero y 10 s del primer periodo
        assertTrue(r.estaEnByoyomi(Piedra.NEGRA));
        assertEquals(20_000, r.getRestanteMs(Piedra.NEGRA));
        assertEquals(3, r.getPeriodos(Piedra.NEGRA));
        assertTrue(r.pulsar());
        r.pulsar();      // blancas juega al instante

        assertEquals(30_000, r.getRestanteMs(Piedra.NEGRA));   // el periodo vuelve entero
        assertEquals(3, r.getPeriodos(Piedra.NEGRA));
        pasan(29_999);
        assertTrue(r.pulsar());
        assertEquals(3, r.getPeriodos(Piedra.NEGRA));
    }

    @Test
    void agotarUnPeriodoLoPierdeYAlQuedarseSinPeriodosSeCae() {
        Reloj r = reloj(0, 30, 3);   // sin tiempo principal: byo-yomi desde la primera jugada
        r.arrancar(Piedra.BLANCA);
        assertTrue(r.estaEnByoyomi(Piedra.BLANCA));
        assertEquals(90_000, r.msHastaCaer());

        pasan(30_000);   // justo un periodo
        assertEquals(2, r.getPeriodos(Piedra.BLANCA));
        assertEquals(30_000, r.getRestanteMs(Piedra.BLANCA));
        pasan(35_000);   // otro periodo y 5 s del último
        assertEquals(1, r.getPeriodos(Piedra.BLANCA));
        assertEquals(25_000, r.getRestanteMs(Piedra.BLANCA));
        assertEquals(25_000, r.msHastaCaer());

        assertTrue(r.pulsar());   // juega: se queda con un periodo, entero
        r.pulsar();
        assertEquals(1, r.getPeriodos(Piedra.BLANCA));
        assertEquals(30_000, r.msHastaCaer());

        pasan(30_000);
        assertTrue(r.haCaido(Piedra.BLANCA));
        assertEquals(0, r.getPeriodos(Piedra.BLANCA));
        assertEquals(0, r.getRestanteMs(Piedra.BLANCA));
        assertFalse(r.estaEnByoyomi(Piedra.BLANCA));
        assertFalse(r.pulsar());
    }

    @Test
    void msHastaCaerSumaElTiempoPrincipalYTodosLosPeriodos() {
        Reloj r = reloj(60, 10, 2);
        r.arrancar(Piedra.NEGRA);
        assertEquals(80_000, r.msHastaCaer());

        pasan(65_000);
        assertEquals(15_000, r.msHastaCaer());
        pasan(15_000);
        assertEquals(0, r.msHastaCaer());
        assertTrue(r.haCaido(Piedra.NEGRA));
    }

    @Test
    void pararDescuentaLoGastadoYAlArrancarDeNuevoSigueDesdeAhi() {
        Reloj r = reloj(600, 30, 3);
        r.arrancar(Piedra.NEGRA);
        pasan(100_000);

        r.parar();       // empieza el recuento
        r.parar();       // parar dos veces no hace nada
        pasan(500_000);  // el recuento no gasta tiempo
        assertEquals(500_000, r.getRestanteMs(Piedra.NEGRA));
        assertEquals(-1, r.msHastaCaer());
        assertThrows(IllegalStateException.class, r::pulsar);

        r.arrancar(Piedra.BLANCA);   // se reanuda y le toca a blancas
        pasan(1_000);
        assertEquals(500_000, r.getRestanteMs(Piedra.NEGRA));
        assertEquals(599_000, r.getRestanteMs(Piedra.BLANCA));
    }

    @Test
    void arrancarElDelOtroParaAntesElQueCorria() {
        Reloj r = reloj(600, 0, 0);
        r.arrancar(Piedra.NEGRA);
        pasan(7_000);

        r.arrancar(Piedra.BLANCA);

        pasan(3_000);
        assertEquals(593_000, r.getRestanteMs(Piedra.NEGRA));
        assertEquals(597_000, r.getRestanteMs(Piedra.BLANCA));
        assertThrows(IllegalArgumentException.class, () -> r.arrancar(Piedra.VACIA));
    }

    @Test
    void sinLimiteNadieCaeNunca() {
        Reloj r = new Reloj(ControlTiempo.SIN_LIMITE, () -> ahora);
        r.arrancar(Piedra.NEGRA);

        pasan(1_000_000_000L);

        assertFalse(r.haCaido(Piedra.NEGRA));
        assertFalse(r.estaEnByoyomi(Piedra.NEGRA));
        assertEquals(-1, r.msHastaCaer());
        assertEquals(0, r.getRestanteMs(Piedra.NEGRA));
        assertTrue(r.pulsar());
        assertEquals(Piedra.BLANCA, r.getEnMarcha());
    }

    @Test
    void siLaHoraRetrocedeNoSeRegalaTiempo() {
        Reloj r = reloj(60, 0, 0);
        r.arrancar(Piedra.NEGRA);

        pasan(-5_000);

        assertEquals(60_000, r.getRestanteMs(Piedra.NEGRA));
    }

    @Test
    void sincronizarLoDejaComoElRelojDelServidorYSigueContando() {
        Reloj servidor = reloj(60, 10, 3);
        servidor.arrancar(Piedra.NEGRA);
        pasan(20_000);
        servidor.pulsar();
        pasan(4_000);   // blancas lleva 4 s pensando cuando se envía CLOCK

        Reloj cliente = reloj(60, 10, 3);
        cliente.sincronizar(servidor.getEnMarcha(), datos(servidor, Piedra.NEGRA), datos(servidor, Piedra.BLANCA));

        assertEquals(Piedra.BLANCA, cliente.getEnMarcha());
        assertEquals(40_000, cliente.getRestanteMs(Piedra.NEGRA));
        assertEquals(56_000, cliente.getRestanteMs(Piedra.BLANCA));
        pasan(6_000);   // el cliente cuenta solo, igual que el servidor
        assertEquals(servidor.getRestanteMs(Piedra.BLANCA), cliente.getRestanteMs(Piedra.BLANCA));
        assertEquals(servidor.msHastaCaer(), cliente.msHastaCaer());
    }

    @Test
    void sincronizarAMitadDeUnPeriodoDeByoyomiConservaLoQueQuedaDeEl() {
        Reloj servidor = reloj(0, 30, 3);
        servidor.arrancar(Piedra.NEGRA);
        pasan(42_000);   // un periodo perdido y 12 s del segundo

        Reloj cliente = reloj(0, 30, 3);
        cliente.sincronizar(servidor.getEnMarcha(), datos(servidor, Piedra.NEGRA), datos(servidor, Piedra.BLANCA));

        assertEquals(18_000, cliente.getRestanteMs(Piedra.NEGRA));
        assertEquals(2, cliente.getPeriodos(Piedra.NEGRA));
        assertTrue(cliente.estaEnByoyomi(Piedra.NEGRA));
        pasan(18_000);   // se acaba ese periodo: queda el último, entero
        assertEquals(1, cliente.getPeriodos(Piedra.NEGRA));
        assertEquals(30_000, cliente.getRestanteMs(Piedra.NEGRA));
        pasan(30_000);
        assertTrue(cliente.haCaido(Piedra.NEGRA));
    }

    @Test
    void sincronizarConElRelojParadoOCaidoNoLoPoneEnMarcha() {
        Reloj cliente = reloj(60, 0, 0);

        cliente.sincronizar(Piedra.VACIA, new long[] {0, 0, 0}, new long[] {25_000, 0, 25_000});

        assertEquals(Piedra.VACIA, cliente.getEnMarcha());
        assertTrue(cliente.haCaido(Piedra.NEGRA));
        pasan(10_000);
        assertEquals(25_000, cliente.getRestanteMs(Piedra.BLANCA));
        assertEquals(-1, cliente.msHastaCaer());
    }

    /** Lo que el servidor envía en CLOCK de un jugador. */
    private static long[] datos(Reloj r, Piedra color) {
        return new long[] {r.getPrincipalMs(color), r.getPeriodos(color), r.getRestanteMs(color)};
    }

    @Test
    void conLaHoraDelSistemaElTiempoBaja() throws InterruptedException {
        Reloj r = new Reloj(new ControlTiempo(60, 0, 0));
        r.arrancar(Piedra.NEGRA);

        Thread.sleep(30);

        assertTrue(r.getRestanteMs(Piedra.NEGRA) < 60_000);
    }
}
