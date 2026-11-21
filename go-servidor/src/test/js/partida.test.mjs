// Tests de partida.js: lo que sabe el cliente web de una partida según lo que va mandando el servidor.
import assert from 'node:assert/strict';
import { test } from 'node:test';

import { Mensaje, leerInicio } from '../../main/resources/web/protocolo.js';
import * as P from '../../main/resources/web/partida.js';

const { PartidaEnRed, DESHACER, REVANCHA } = P;

/** Una partida que empieza con ese START; la hora la lleva `reloj.ms` (a mano). */
function partida(start = 'START|7|9|6.5|ana|luis|NEGRA|0|0|0|0') {
  const reloj = { ms: 1000 };
  const p = new PartidaEnRed(leerInicio(Mensaje.parsear(start)), () => '10:30', () => reloj.ms);
  return { p, reloj };
}

function recibir(p, ...lineas) {
  return lineas.map((linea) => p.aplicar(Mensaje.parsear(linea))).flat();
}

test('START y las jugadas que llegan detrás: tablero, turno, capturas y estado', () => {
  const { p } = partida();
  assert.equal(p.miColor, 'NEGRA');
  assert.equal(p.colorRival, 'BLANCA');
  assert.ok(p.esJugador && p.miTurno && !p.terminada && !p.tieneReloj);
  assert.equal(p.textoEstado(), 'Te toca (negras).');
  // Las negras capturan la piedra blanca de la esquina (0, 0)
  assert.deepEqual(recibir(p, 'MOVED|NEGRA|1|0'), ['partida']);
  assert.equal(p.textoEstado(), 'Le toca a luis (blancas).');
  recibir(p, 'MOVED|BLANCA|0|0', 'MOVED|NEGRA|0|1');
  assert.equal(p.partida.get(0, 0), 'VACIA');
  assert.equal(p.aviso, 'ana (negras) captura 1 piedra.');
  assert.equal(p.jugador('NEGRA').capturas, 1);
  assert.deepEqual(p.jugador('NEGRA'), { nombre: 'ana', esYo: true, capturas: 1, tieneElTurno: false, acepta: false,
    ausenteS: null });
  assert.equal(p.jugador('BLANCA').tieneElTurno, true);
  recibir(p, 'MOVED|BLANCA|5|5');
  assert.equal(p.aviso, '');   // una jugada sin capturas borra el aviso anterior
});

test('espectador: no puede tocar nada, ni pedir deshacer ni revancha', () => {
  const { p } = partida('START|3|9|6.5|ana|luis|ESPECTADOR|0|0|0|0');
  assert.equal(p.miColor, null);
  assert.equal(p.colorRival, null);
  assert.equal(p.esJugador, false);
  assert.equal(p.textoEstado(), 'Le toca a ana (negras).');
  assert.equal(p.queHacerEn(4, 4), null);
  assert.equal(p.sePuedeJugarEn(4, 4), false);
  recibir(p, 'MOVED|NEGRA|4|4', 'UNDO|NEGRA');
  assert.deepEqual(p.acciones(), { deshacer: null, pasar: false, rendirse: false, aceptar: false, reanudar: false,
    revancha: null });
  recibir(p, 'PASSED|BLANCA', 'PASSED|NEGRA', 'SCORING');
  assert.equal(p.textoEstado(), 'Recuento: los jugadores marcan los grupos muertos.');
  assert.equal(p.queHacerEn(4, 4), null);
  recibir(p, 'GAME_OVER|BLANCA|ABANDONO|0.0|0.0');
  assert.equal(p.textoEstado(), 'Ganan las blancas por abandono.');
  assert.equal(p.acciones().revancha, null);
});

test('queHacerEn: MOVE si vale; si no, por qué (sin enviar nada)', () => {
  const { p } = partida();
  assert.deepEqual(p.queHacerEn(2, 3), { comando: 'MOVE', campos: [2, 3] });
  assert.equal(p.sePuedeJugarEn(2, 3), true);
  recibir(p, 'MOVED|NEGRA|2|3');
  assert.deepEqual(p.queHacerEn(4, 4), { motivo: 'No es tu turno.' });
  recibir(p, 'MOVED|BLANCA|4|4');
  assert.deepEqual(p.queHacerEn(4, 4), { motivo: 'Esa intersección ya está ocupada.' });
  assert.equal(p.sePuedeJugarEn(4, 4), false);
});

test('el servidor dice que no vale (INVALID): se enseña por qué', () => {
  const { p } = partida();
  assert.deepEqual(recibir(p, 'INVALID|KO'), ['partida']);
  assert.match(p.aviso, /ko/);
  p.setAviso('otra cosa');
  assert.equal(p.aviso, 'otra cosa');
  assert.equal(P.textoInvalida('SUICIDIO'), 'Jugada prohibida: tu grupo se quedaría sin libertades (suicidio).');
  assert.equal(P.textoInvalida('LO_QUE_SEA'), 'Esa jugada no vale.');
});

test('deshacer: pedirlo tras jugar, esperar, que lo rechacen y que lo concedan', () => {
  const { p } = partida();
  assert.equal(p.acciones().deshacer, null);   // aún no he jugado
  recibir(p, 'MOVED|NEGRA|2|2');
  assert.equal(p.acciones().deshacer, DESHACER.PEDIR);
  p.anotarDeshacer();
  assert.equal(p.acciones().deshacer, DESHACER.PEDIDO);
  recibir(p, 'UNDO_DECLINE');
  assert.equal(p.acciones().deshacer, DESHACER.PEDIR);
  assert.equal(p.mensajes.at(-1).texto, 'Tu rival no ha permitido deshacer.');
  p.anotarDeshacer();
  assert.deepEqual(recibir(p, 'UNDONE|NEGRA'), ['partida', 'mensajes']);
  assert.equal(p.partida.get(2, 2), 'VACIA');
  assert.equal(p.miTurno, true);
  assert.equal(p.acciones().deshacer, null);
  assert.equal(p.aviso, 'Jugada deshecha.');
  // Un error (p. ej. ya no se puede deshacer) deja volver a pedirlo
  recibir(p, 'MOVED|NEGRA|2|2');
  p.anotarDeshacer();
  recibir(p, 'ERROR|No hay nada que deshacer.');
  assert.equal(p.acciones().deshacer, DESHACER.PEDIR);
  assert.equal(p.aviso, 'No se ha podido: No hay nada que deshacer.');
});

test('deshacer: el rival lo pide; se concede, se rechaza o jugar lo rechaza', () => {
  const { p } = partida();
  recibir(p, 'MOVED|NEGRA|2|2', 'MOVED|BLANCA|6|6', 'UNDO|BLANCA');
  assert.equal(p.acciones().deshacer, DESHACER.CONCEDER);
  assert.match(p.mensajes.at(-1).texto, /^luis \(blancas\) pide deshacer/);
  p.anotarRechazoDeshacer();
  assert.equal(p.acciones().deshacer, null);
  recibir(p, 'UNDO|BLANCA');
  p.anotarDeshacer();   // concedido: no queda pedido por nuestra parte
  assert.equal(p.acciones().deshacer, null);
  recibir(p, 'UNDONE|BLANCA');
  assert.equal(p.partida.get(6, 6), 'VACIA');
  assert.equal(p.partida.turno, 'BLANCA');
  recibir(p, 'MOVED|BLANCA|6|6', 'UNDO|BLANCA', 'MOVED|NEGRA|3|3');
  assert.equal(p.acciones().deshacer, DESHACER.PEDIR);   // he jugado: la petición del rival ya no vale
  recibir(p, 'UNDO|NEGRA');   // el servidor no me manda mi propia petición, pero si llegara, se ignora
  assert.equal(p.acciones().deshacer, DESHACER.PEDIR);
});

test('recuento: marcar, puntuación provisional, aceptar, cambios que anulan y reanudar', () => {
  const { p } = partida();
  recibir(p, 'MOVED|NEGRA|4|4', 'MOVED|BLANCA|0|0');
  assert.equal(p.recuento(), null);
  assert.deepEqual(recibir(p, 'PASSED|NEGRA'), ['partida', 'mensajes']);
  assert.equal(p.aviso, 'ana (negras) pasa.');
  recibir(p, 'PASSED|BLANCA', 'SCORING');
  assert.equal(p.textoEstado(), 'Recuento: toca los grupos muertos y pulsa «Aceptar».');
  assert.deepEqual(p.queHacerEn(0, 0), { comando: 'MARK', campos: [0, 0] });
  assert.equal(p.queHacerEn(1, 1), null);   // una casilla vacía no se marca
  assert.equal(p.sePuedeJugarEn(1, 1), false);
  assert.deepEqual(p.acciones(), { deshacer: null, pasar: false, rendirse: true, aceptar: true, reanudar: true,
    revancha: null });
  // Sin muertas: una piedra de cada uno, todo el resto neutral
  assert.deepEqual(p.recuento().puntos, { negras: 1, blancas: 7.5 });
  recibir(p, 'DEAD|0,0');
  const r = p.recuento();
  assert.deepEqual([...r.muertas], ['0,0']);
  assert.equal(r.territorio.length, 80);
  assert.deepEqual(r.puntos, { negras: 81, blancas: 6.5 });
  recibir(p, 'ACCEPTED|NEGRA');
  assert.equal(p.acciones().aceptar, false);
  assert.equal(p.jugador('NEGRA').acepta, true);
  assert.equal(p.textoEstado(), 'Recuento: has aceptado; falta tu rival.');
  recibir(p, 'DEAD|');   // cualquier cambio anula las aceptaciones
  assert.equal(p.jugador('NEGRA').acepta, false);
  assert.equal(p.recuento().muertas.size, 0);
  recibir(p, 'DEAD|0,0', 'RESUMED');
  assert.equal(p.recuento(), null);
  assert.equal(p.partida.fase, 'JUGANDO');
  assert.equal(p.aviso, 'Se reanuda la partida.');
  recibir(p, 'PASSED|NEGRA', 'PASSED|BLANCA', 'SCORING');
  assert.equal(p.recuento().muertas.size, 0);   // al volver al recuento se empieza de cero
});

test('fin por puntos: se queda el recuento con los puntos del servidor, y revancha', () => {
  const { p } = partida();
  recibir(p, 'MOVED|NEGRA|4|4', 'MOVED|BLANCA|0|0', 'PASSED|NEGRA', 'PASSED|BLANCA', 'SCORING', 'DEAD|0,0',
    'ACCEPTED|NEGRA', 'ACCEPTED|BLANCA');
  assert.deepEqual(recibir(p, 'GAME_OVER|NEGRA|PUNTOS|81.0|6.5'), ['partida', 'reloj', 'mensajes']);
  assert.ok(p.terminada);
  assert.deepEqual(p.final, { ganador: 'NEGRA', motivo: 'PUNTOS', puntosNegras: 81, puntosBlancas: 6.5 });
  assert.equal(p.textoEstado(), '¡Has ganado! Ganan las negras por 74,5 puntos.');
  assert.deepEqual(p.recuento().puntos, { negras: 81, blancas: 6.5 });
  assert.equal(p.recuento().muertas.size, 1);
  assert.equal(p.mensajes.at(-1).texto, 'Partida terminada: ganan las negras por 74,5 puntos.');
  assert.deepEqual(p.acciones(), { deshacer: null, pasar: false, rendirse: false, aceptar: false, reanudar: false,
    revancha: REVANCHA.PEDIR });
  assert.equal(p.queHacerEn(3, 3), null);
  recibir(p, 'REMATCH|luis');
  assert.equal(p.acciones().revancha, REVANCHA.ACEPTAR);
  assert.equal(p.mensajes.at(-1).texto, 'luis quiere la revancha.');
  p.anotarRevancha();
  assert.equal(p.acciones().revancha, REVANCHA.PEDIDA);
  recibir(p, 'ERROR|Tu rival ya no está.');
  assert.equal(p.acciones().revancha, REVANCHA.ACEPTAR);
});

test('fin por abandono en el recuento: el recuento no se queda a medias', () => {
  const { p } = partida('START|7|9|6.5|ana|luis|BLANCA|0|0|0|0');
  recibir(p, 'MOVED|NEGRA|4|4', 'PASSED|BLANCA', 'PASSED|NEGRA', 'SCORING', 'DEAD|4,4', 'GAME_OVER|BLANCA|ABANDONO|0.0|0.0');
  assert.equal(p.recuento(), null);
  assert.equal(p.textoEstado(), '¡Has ganado! Ganan las blancas por abandono.');
  const { p: otra } = partida();
  recibir(otra, 'GAME_OVER|BLANCA|TIEMPO|0.0|0.0');
  assert.equal(otra.textoEstado(), 'Has perdido. Ganan las blancas por tiempo.');
  const { p: empate } = partida();
  recibir(empate, 'GAME_OVER|VACIA|PUNTOS|40.0|40.0');
  assert.equal(empate.textoEstado(), 'Empate a 40 puntos.');
});

test('textoResultado, textoDecimal y nombreColor', () => {
  const final = (ganador, motivo, n = 0, b = 0) => ({ ganador, motivo, puntosNegras: n, puntosBlancas: b });
  assert.equal(P.textoResultado(final('BLANCA', 'PUNTOS', 40, 41)), 'Ganan las blancas por 1 punto');
  assert.equal(P.textoResultado(final('NEGRA', 'PUNTOS', 45, 41.5)), 'Ganan las negras por 3,5 puntos');
  assert.equal(P.textoResultado(final('NEGRA', 'DESCONEXION')), 'Ganan las negras por desconexión');
  assert.equal(P.textoResultado(final('VACIA', 'PUNTOS', 7.5, 7.5)), 'Empate a 7,5 puntos');
  assert.equal(P.textoDecimal(6.5), '6,5');
  assert.equal(P.textoDecimal(7), '7');
  assert.equal(P.nombreColor('NEGRA'), 'negras');
  assert.equal(P.nombreColor('BLANCA'), 'blancas');
});

test('relojes: CLOCK los pone en hora y cuentan solos; alarma, byo-yomi y sin tiempo', () => {
  const { p, reloj } = partida('START|7|9|6.5|ana|luis|NEGRA|60|10|3|0');
  assert.ok(p.tieneReloj);
  assert.deepEqual(p.relojDe('NEGRA'), { texto: '1:00', detalle: '+ 3 × 10 s', corre: false, alarma: false });
  assert.deepEqual(recibir(p, 'CLOCK|NEGRA|60000|3|60000|60000|3|60000'), ['reloj']);
  reloj.ms += 31000;
  assert.deepEqual(p.relojDe('NEGRA'), { texto: '0:29', detalle: '+ 3 × 10 s', corre: true, alarma: true });
  assert.equal(p.relojDe('BLANCA').corre, false);
  reloj.ms += 30000;   // se le acaba el tiempo principal: byo-yomi
  assert.deepEqual(p.relojDe('NEGRA'), { texto: '0:09', detalle: 'Byo-yomi · quedan 3', corre: true, alarma: true });
  reloj.ms += 20000;
  assert.equal(p.relojDe('NEGRA').detalle, 'Último periodo');
  reloj.ms += 10000;
  assert.equal(p.relojDe('NEGRA').detalle, 'Sin tiempo');
  recibir(p, 'GAME_OVER|BLANCA|TIEMPO|0.0|0.0');
  assert.equal(p.relojDe('NEGRA').corre, false);
  const { p: sinLimite } = partida();
  assert.equal(sinLimite.relojDe('NEGRA'), null);
});

test('AWAY y BACK: cuenta atrás de quien se ha cortado', () => {
  const { p, reloj } = partida();
  assert.equal(p.hayAusentes, false);
  recibir(p, 'AWAY|BLANCA|60');
  assert.ok(p.hayAusentes);
  assert.equal(p.jugador('BLANCA').ausenteS, 60);
  reloj.ms += 15500;
  assert.equal(p.jugador('BLANCA').ausenteS, 45);
  reloj.ms += 100000;
  assert.equal(p.jugador('BLANCA').ausenteS, 0);
  assert.match(p.mensajes.at(-1).texto, /^luis \(blancas\) ha perdido la conexión\. Tiene 60 s/);
  recibir(p, 'BACK|BLANCA');
  assert.equal(p.jugador('BLANCA').ausenteS, null);
  assert.equal(p.mensajes.at(-1).texto, 'luis (blancas) ha vuelto a la partida.');
  recibir(p, 'AWAY|BLANCA|60', 'GAME_OVER|NEGRA|DESCONEXION|0.0|0.0');
  assert.equal(p.hayAusentes, false);
});

test('chat, avisos y el máximo de mensajes', () => {
  const { p } = partida();
  assert.deepEqual(recibir(p, 'CHAT|luis|hola | qué tal'), ['mensajes']);
  assert.deepEqual(p.mensajes[0], { tipo: 'chat', autor: 'luis', texto: 'hola | qué tal', hora: '10:30' });
  recibir(p, 'INFO|Partida guardada.');
  assert.deepEqual(p.mensajes[1], { tipo: 'aviso', autor: '', texto: 'Partida guardada.', hora: '10:30' });
  p.avisar('Reconectando…');
  assert.equal(p.mensajes[2].texto, 'Reconectando…');
  for (let i = 0; i < P.MAXIMO_MENSAJES + 5; i++) {
    recibir(p, `CHAT|luis|${i}`);
  }
  assert.equal(p.mensajes.length, P.MAXIMO_MENSAJES);
  assert.equal(p.mensajes.at(-1).texto, String(P.MAXIMO_MENSAJES + 4));
});

test('hándicap: empiezan las blancas con las piedras de ventaja puestas', () => {
  const { p } = partida('START|8|9|0.5|ana|luis|BLANCA|0|0|0|4');
  assert.equal(p.partida.get(6, 2), 'NEGRA');
  assert.ok(p.miTurno);
  assert.equal(p.acciones().deshacer, null);   // las piedras de ventaja no se deshacen
  assert.equal(p.sePuedeJugarEn(6, 2), false);
  assert.equal(p.nombreDe('NEGRA'), 'ana');
  assert.equal(p.inicio.handicap, 4);
});

test('lo que no es de la partida no cambia nada', () => {
  const { p } = partida();
  for (const linea of ['PLAYERS|ana,JUGANDO', 'GAMES|', 'STATS|1|1|0|0|1210', 'PONG', 'START|8|9|6.5|a|b|NEGRA|0|0|0|0']) {
    assert.deepEqual(recibir(p, linea), [], linea);
  }
  // Una jugada que aquí no vale (no debería pasar): se avisa y el tablero no cambia
  recibir(p, 'MOVED|BLANCA|4|4');
  assert.match(p.aviso, /^Jugada recibida que no vale aquí/);
  assert.equal(p.partida.get(4, 4), 'VACIA');
});
