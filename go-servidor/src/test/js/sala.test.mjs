// Tests de sala.js: el estado de la sala según lo que manda el servidor y las opciones de «Nueva partida».
import assert from 'node:assert/strict';
import { test } from 'node:test';

import { Mensaje } from '../../main/resources/web/protocolo.js';
import * as S from '../../main/resources/web/sala.js';

const { Sala } = S;

function sala() {
  return new Sala('ana', () => '10:30');
}

function recibir(s, linea) {
  return s.aplicar(Mensaje.parsear(linea));
}

const OPCIONES = { tamano: 9, color: 'AZAR', tiempo: 0, ventaja: 0, komi: '7.5' };

test('leerOpciones: lo mismo que el CREATE del escritorio (tamaño, komi, color, tiempo en 3 campos, ventaja)', () => {
  assert.deepEqual(S.leerOpciones(OPCIONES), { campos: ['9', '7.5', 'AZAR', '0', '0', '0', '0'] });
  assert.deepEqual(S.leerOpciones({ tamano: 19, color: 'BLANCA', tiempo: 3, ventaja: 4, komi: '0,5' }),
    { campos: ['19', '0.5', 'BLANCA', '600', '30', '3', '4'] });
  assert.deepEqual(S.leerOpciones({ ...OPCIONES, tiempo: 1, komi: ' 6 ' }).campos.slice(1, 6),
    ['6.0', 'AZAR', '60', '10', '3']);
});

test('leerOpciones: komi que no es un número, fuera de rango o que no va de 0,5 en 0,5', () => {
  for (const komi of ['', 'siete', '-1', '7.5.1', '1e1', '7,']) {
    assert.match(S.leerOpciones({ ...OPCIONES, komi }).error, /número/, komi);
  }
  assert.match(S.leerOpciones({ ...OPCIONES, komi: '50.5' }).error, /entre 0 y 50/);
  assert.match(S.leerOpciones({ ...OPCIONES, komi: '7.2' }).error, /0,5 en 0,5/);
  assert.deepEqual(S.leerOpciones({ ...OPCIONES, komi: '50' }).campos[1], '50.0');
  assert.deepEqual(S.leerOpciones({ ...OPCIONES, komi: '0' }).campos[1], '0.0');
});

test('leerOpciones: tablero, color, tiempo o ventaja que no existen', () => {
  for (const mal of [{ tamano: 10 }, { color: 'ROJA' }, { tiempo: 9 }, { tiempo: -1 }, { ventaja: 1 }, { ventaja: 10 }]) {
    assert.match(S.leerOpciones({ ...OPCIONES, ...mal }).error, /no son válidas/, JSON.stringify(mal));
  }
});

test('komiPara: 7,5 sin ventaja y 0,5 con ella', () => {
  assert.equal(S.komiPara(0), 7.5);
  assert.equal(S.komiPara(2), 0.5);
  assert.equal(S.komiPara(9), 0.5);
});

test('las listas de opciones coinciden con las del escritorio', () => {
  assert.deepEqual([...S.TAMANOS], [9, 13, 19]);
  assert.deepEqual(S.TIEMPOS.map((t) => [t.control.principalS, t.control.byoyomiS, t.control.periodos]),
    [[0, 0, 0], [60, 10, 3], [300, 20, 3], [600, 30, 3], [1800, 30, 5]]);
  assert.equal(S.TIEMPOS[0].descripcion, 'Sin límite');
  assert.equal(S.TIEMPOS[3].descripcion, 'Normal (10 min + 3x30 s)');
  assert.deepEqual([...S.VENTAJAS], [0, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.deepEqual(S.BOTS.map((b) => b.nombre), ['IA·Fácil', 'IA·Normal', 'IA·Difícil', 'IA·Experta']);
});

test('esBot: solo los nombres con punto medio (nadie puede llamarse así)', () => {
  assert.equal(S.esBot('IA·Fácil'), true);
  assert.equal(S.esBot('ana'), false);
});

test('textos: tablero, estados, ganador y motivo', () => {
  assert.equal(S.textoTablero(19, 0), '19x19');
  assert.equal(S.textoTablero(19, 4), '19x19 +4');
  assert.deepEqual(['SALA', 'JUGANDO', 'MIRANDO', 'otro'].map(S.textoEstadoJugador),
    ['en sala', 'jugando', 'mirando', 'en sala']);
  assert.deepEqual(['ESPERANDO', 'JUGANDO', 'RECUENTO'].map(S.textoEstadoPartida),
    ['Esperando rival', 'En juego', 'Recuento']);
  assert.deepEqual(['NEGRA', 'BLANCA', 'VACIA'].map(S.textoGanador), ['ganan negras', 'ganan blancas', 'empate']);
  assert.deepEqual(['PUNTOS', 'ABANDONO', 'TIEMPO', 'DESCONEXION'].map(S.textoMotivo),
    ['por puntos', 'por abandono', 'por tiempo', 'por desconexión']);
});

test('PLAYERS y GAMES: se guardan; los bots salen al final de la lista', () => {
  const s = sala();
  assert.deepEqual(recibir(s, 'PLAYERS|IA·Fácil,SALA;ana,SALA;luis,JUGANDO;IA·Normal,JUGANDO'), ['jugadores']);
  assert.deepEqual(s.jugadores.map((j) => j.nombre), ['ana', 'luis', 'IA·Fácil', 'IA·Normal']);
  assert.deepEqual(recibir(s, 'GAMES|3,ana,,9,ESPERANDO,0,0,0,0;4,luis,pepe,19,JUGANDO,600,30,3,2'), ['partidas']);
  assert.equal(s.partidas.length, 2);
  assert.equal(s.partidas[1].handicap, 2);
  recibir(s, 'PLAYERS|');
  assert.deepEqual(s.jugadores, []);
});

test('botsDisponibles: libre solo si está en la sala y no jugando; los que faltan, no libres', () => {
  const s = sala();
  recibir(s, 'PLAYERS|ana,SALA;IA·Fácil,SALA;IA·Normal,JUGANDO;IA·Experta,MIRANDO');
  assert.deepEqual(s.botsDisponibles().map((b) => [b.nombre, b.libre]),
    [['IA·Fácil', true], ['IA·Normal', false], ['IA·Difícil', false], ['IA·Experta', false]]);
  assert.equal(s.botsDisponibles()[3].nivel, 'Experta');
});

test('sePuedeRetar: no a uno mismo, ni a quien juega o no está', () => {
  const s = sala();
  recibir(s, 'PLAYERS|ana,SALA;luis,SALA;pepe,JUGANDO');
  assert.equal(s.sePuedeRetar('luis'), true);
  assert.equal(s.sePuedeRetar('ana'), false);
  assert.equal(s.sePuedeRetar('pepe'), false);
  assert.equal(s.sePuedeRetar('nadie'), false);
});

test('CHAT, INFO y ERROR van al chat con la hora; el texto con | se conserva', () => {
  const s = sala();
  assert.deepEqual(recibir(s, 'CHAT|luis|hola | qué tal'), ['mensajes']);
  recibir(s, 'INFO|Bienvenida');
  recibir(s, 'ERROR|Ya estás en una partida.');
  assert.deepEqual(s.mensajes, [
    { tipo: 'chat', autor: 'luis', texto: 'hola | qué tal', hora: '10:30' },
    { tipo: 'aviso', autor: '', texto: 'Bienvenida', hora: '10:30' },
    { tipo: 'aviso', autor: '', texto: 'No se ha podido: Ya estás en una partida.', hora: '10:30' },
  ]);
});

test('el chat guarda como mucho MAXIMO_MENSAJES: se van los más viejos', () => {
  const s = sala();
  for (let i = 0; i < S.MAXIMO_MENSAJES + 5; i++) {
    recibir(s, `CHAT|luis|mensaje ${i}`);
  }
  assert.equal(s.mensajes.length, S.MAXIMO_MENSAJES);
  assert.equal(s.mensajes[0].texto, 'mensaje 5');
});

test('avisar apunta un aviso propio', () => {
  const s = sala();
  s.avisar('Conexión recuperada.');
  assert.equal(s.mensajes[0].texto, 'Conexión recuperada.');
});

test('retos: se guardan, uno por retador, y se quitan al contestar', () => {
  const s = sala();
  assert.deepEqual(recibir(s, 'CHALLENGE|luis|9|7.5|NEGRA|0|0|0|0'), ['retos', 'mensajes']);
  recibir(s, 'CHALLENGE|pepe|19|0.5|AZAR|600|30|3|3');
  recibir(s, 'CHALLENGE|luis|13|6.5|BLANCA|0|0|0|0');
  assert.deepEqual(s.retos.map((r) => [r.retador, r.tamano]), [['pepe', 19], ['luis', 13]]);
  s.quitarReto('pepe');
  assert.deepEqual(s.retos.map((r) => r.retador), ['luis']);
  s.quitarReto('nadie');
  assert.equal(s.retos.length, 1);
});

test('retos: se olvidan los de quien se va o se pone a jugar o a mirar (el servidor los anula sin avisar)', () => {
  const s = sala();
  recibir(s, 'PLAYERS|ana,SALA;luis,SALA;pepe,SALA;rosa,SALA');
  recibir(s, 'CHALLENGE|luis|9|7.5|NEGRA|0|0|0|0');
  recibir(s, 'CHALLENGE|pepe|9|7.5|NEGRA|0|0|0|0');
  recibir(s, 'CHALLENGE|rosa|9|7.5|NEGRA|0|0|0|0');
  assert.deepEqual(recibir(s, 'PLAYERS|ana,SALA;luis,SALA;pepe,SALA;rosa,SALA'), ['jugadores']);
  assert.equal(s.retos.length, 3);
  assert.deepEqual(recibir(s, 'PLAYERS|ana,SALA;luis,SALA;pepe,JUGANDO'), ['jugadores', 'retos', 'mensajes']);
  assert.deepEqual(s.retos.map((r) => r.retador), ['luis']);
  assert.match(s.mensajes.at(-1).texto, /^El reto de rosa ya no vale/);
  assert.deepEqual(recibir(s, 'PLAYERS|ana,SALA;luis,MIRANDO'), ['jugadores', 'retos', 'mensajes']);
  assert.equal(s.retos.length, 0);
});

test('textoReto: tablero, komi con coma, tiempo, ventaja y el color de quien recibe', () => {
  const s = sala();
  recibir(s, 'CHALLENGE|luis|19|0.5|NEGRA|600|30|3|4');
  assert.equal(S.textoReto(s.retos[0]),
    '19x19, komi 0,5, 10 min + 3x30 s, 4 piedras de ventaja para las negras. Tú llevas blancas.');
  recibir(s, 'CHALLENGE|pepe|9|7.5|AZAR|0|0|0|0');
  assert.equal(S.textoReto(s.retos[1]), '9x9, komi 7,5, sin límite. Los colores se sortean.');
  recibir(s, 'CHALLENGE|ines|9|7.5|BLANCA|0|0|0|0');
  assert.match(S.textoReto(s.retos[2]), /Tú llevas negras\.$/);
});

test('CHALLENGE_DECLINE y REMATCH avisan en el chat', () => {
  const s = sala();
  assert.deepEqual(recibir(s, 'CHALLENGE_DECLINE|luis'), ['mensajes']);
  assert.deepEqual(recibir(s, 'REMATCH|luis'), ['mensajes']);
  assert.deepEqual(s.mensajes.map((m) => m.texto), ['luis no ha aceptado tu reto.', 'luis quiere la revancha.']);
});

test('STATS y RANKING', () => {
  const s = sala();
  assert.equal(s.estadisticas, null);
  assert.equal(s.ranking, null);
  assert.deepEqual(recibir(s, 'STATS|10|6|3|1|1234'), ['estadisticas']);
  assert.deepEqual(s.estadisticas, { partidas: 10, ganadas: 6, perdidas: 3, empatadas: 1, elo: 1234 });
  assert.deepEqual(recibir(s, 'RANKING|luis,12,9,1400;ana,10,6,1234'), ['ranking']);
  assert.deepEqual(s.ranking.map((r) => r.nombre), ['luis', 'ana']);
  recibir(s, 'RANKING|');
  assert.deepEqual(s.ranking, []);
});

test('partida rápida: ERROR o START apagan la búsqueda y lo avisan', () => {
  const s = sala();
  s.setBuscando(true);
  assert.equal(s.buscando, true);
  assert.deepEqual(recibir(s, 'ERROR|Ya estás buscando.'), ['busqueda', 'mensajes']);
  assert.equal(s.buscando, false);
  assert.deepEqual(recibir(s, 'ERROR|Otra cosa.'), ['mensajes'], 'sin búsqueda, no hay nada que repintar');
  s.setBuscando(true);
  assert.deepEqual(recibir(s, 'START|1|9|7.5|ana|luis|NEGRA|0|0|0|0'), ['busqueda', 'retos', 'inicio']);
  assert.equal(s.buscando, false);
});

test('START: guarda los datos de la partida y borra los retos pendientes; olvidarInicio lo recoge', () => {
  const s = sala();
  recibir(s, 'CHALLENGE|luis|9|7.5|AZAR|0|0|0|0');
  assert.deepEqual(recibir(s, 'START|5|19|0.5|IA·Fácil|ana|BLANCA|600|30|3|4'), ['retos', 'inicio']);
  assert.equal(s.retos.length, 0);
  assert.equal(s.inicio.id, 5);
  assert.equal(s.inicio.tamano, 19);
  assert.equal(s.inicio.papel, 'BLANCA');
  assert.equal(s.inicio.handicap, 4);
  s.olvidarInicio();
  assert.equal(s.inicio, null);
});

test('lo que es de la partida (MOVED, PASSED, CLOCK...) no es de la sala', () => {
  const s = sala();
  for (const linea of ['MOVED|NEGRA|3|4', 'PASSED|BLANCA', 'CLOCK|NEGRA|1|1|1|1|1|1', 'GAME_OVER|NEGRA|PUNTOS|9.0|3.5',
    'SCORING', 'DEAD|', 'PING']) {
    assert.deepEqual(recibir(s, linea), [], linea);
  }
});

test('hora por defecto: «hh:mm»', () => {
  const s = new Sala('ana');
  s.avisar('algo');
  assert.match(s.mensajes[0].hora, /^\d{1,2}:\d{2}$/);
  assert.equal(s.nombre, 'ana');
});

const FILA_PUNTOS = '5,2026-11-02T15:48:49,9,NEGRA,luis,NEGRA,PUNTOS,12.0,8.5,80,1210,16';
const FILA_ABANDONO = '4,2026-11-01T09:05:00,19,BLANCA,,NEGRA,ABANDONO,,,12,,';

test('HISTORY: guarda las partidas; aún no hay historial hasta que llega', () => {
  const s = sala();
  assert.equal(s.historial, null);
  assert.deepEqual(recibir(s, `HISTORY|${FILA_PUNTOS};${FILA_ABANDONO}`), ['historial']);
  assert.deepEqual(s.historial.map((f) => f.id), [5, 4]);
  assert.deepEqual(recibir(s, 'HISTORY|'), ['historial']);
  assert.deepEqual(s.historial, []);
});

test('textoFilaHistorial: ganada, perdida y empatada vistas desde el color del jugador', () => {
  const [puntos, abandono] = recibirHistorial(`${FILA_PUNTOS};${FILA_ABANDONO}`);
  assert.deepEqual(S.textoFilaHistorial(puntos), { titulo: 'Contra luis', resultado: 'Ganada por puntos',
    clase: 'ganada', detalle: '02/11/2026 15:48 · 9 x 9 · con negras · 80 movimientos · Elo 1210 (+16)' });
  assert.deepEqual(S.textoFilaHistorial(abandono), { titulo: 'Un jugador que ya no está',
    resultado: 'Perdida por abandono', clase: 'perdida', detalle: '01/11/2026 09:05 · 19 x 19 · con blancas · 12 movimientos' });
  const empate = recibirHistorial('1,2026-11-02T15:48:49,9,BLANCA,eva,VACIA,PUNTOS,7.5,7.5,60,1200,-3')[0];
  assert.equal(S.textoFilaHistorial(empate).resultado, 'Empate');
  assert.equal(S.textoFilaHistorial(empate).clase, 'empatada');
  assert.match(S.textoFilaHistorial(empate).detalle, /Elo 1200 \(-3\)$/);
  const sinCambio = { ...puntos, cambioElo: null };
  assert.match(S.textoFilaHistorial(sinCambio).detalle, /Elo 1210$/);
  assert.match(S.textoFilaHistorial({ ...puntos, miColor: 'BLANCA', ganador: 'NEGRA', motivo: 'TIEMPO' }).resultado,
    /^Perdida por tiempo$/);
});

function recibirHistorial(lista) {
  const s = sala();
  recibir(s, `HISTORY|${lista}`);
  return s.historial;
}

test('REPLAY: la sala crea la repetición, olvidarRepeticion la recoge y un REPLAY dañado se avisa en el chat', () => {
  const s = sala();
  assert.equal(s.repeticion, null);
  const linea = 'REPLAY|7|2026-11-02T15:48:49|9|6.5|ana|luis|NEGRA|ABANDONO|||BLANCA,ABANDONO,,,0,0|0';
  assert.deepEqual(recibir(s, linea), ['repeticion']);
  assert.equal(s.repeticion.id, 7);
  assert.equal(s.repeticion.total, 1);
  s.olvidarRepeticion();
  assert.equal(s.repeticion, null);
  // dos jugadas en la misma casilla: los datos están dañados
  const danada = 'REPLAY|8|2026-11-02T15:48:49|9|6.5|ana|luis|NEGRA|PUNTOS|||NEGRA,JUGADA,1,1,0,0;BLANCA,JUGADA,1,1,0,0|0';
  assert.deepEqual(recibir(s, danada), ['mensajes', 'errorRepeticion']);
  assert.match(s.errorRepeticion, /^No se ha podido abrir la repetición: .*CASILLA_OCUPADA/);
  assert.equal(s.repeticion, null);
  assert.match(s.mensajes.at(-1).texto, /No se ha podido abrir la repetición: .*CASILLA_OCUPADA/);
  assert.deepEqual(recibir(s, 'REPLAY|9|fecha|9|6.5|a|b|NEGRA|PUNTOS|||NEGRA,SALTO,1,1,0,0'), ['mensajes', 'errorRepeticion']);
});
