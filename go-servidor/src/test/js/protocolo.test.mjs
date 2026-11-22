// Tests de protocolo.js. Se lanzan con: node --test go-servidor/src/test/js/ (o desde ./mvnw test).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import * as P from '../../main/resources/web/protocolo.js';

const { Mensaje } = P;
const cruce = JSON.parse(readFileSync(new URL('./protocolo-cruce.json', import.meta.url), 'utf8'));

test('las constantes y los comandos son los de Java (protocolo-cruce.json, hecho con Protocol.java)', () => {
  assert.equal(P.VERSION, cruce.version);
  assert.deepEqual([...P.COMANDOS], cruce.comandos);
  assert.deepEqual([...P.CAPACIDADES], cruce.capacidades);
  assert.equal(P.INTERVALO_PING_MS, cruce.intervaloPingMs);
  assert.equal(P.TIEMPO_SIN_NOTICIAS_MS, cruce.sinNoticiasMs);
  assert.equal(P.PLAZO_RECONEXION_S, cruce.plazoReconexionS);
  assert.equal(P.LONGITUD_MAXIMA_CHAT, cruce.longitudChat);
  assert.equal(P.LONGITUD_MAXIMA_NOMBRE, cruce.longitudNombre);
  assert.equal(P.KOMI_PARTIDA_RAPIDA, cruce.komiRapida);
  assert.equal(P.TIEMPO_PRINCIPAL_MAXIMO_S, cruce.principalMaximoS);
  assert.equal(P.BYOYOMI_MAXIMO_S, cruce.byoyomiMaximoS);
  assert.equal(P.PERIODOS_MAXIMOS, cruce.periodosMaximos);
});

test('parsear lee cada línea de muestra igual que Mensaje.parsear de Java', () => {
  for (const muestra of cruce.muestras) {
    const m = Mensaje.parsear(muestra.linea);
    assert.equal(m.comando, muestra.comando, muestra.linea);
    assert.equal(m.numeroCampos, muestra.campos.length, muestra.linea);
    muestra.campos.forEach((campo, i) => assert.equal(m.getCampo(i), campo, muestra.linea));
    if (muestra.resto0 !== null) {
      assert.equal(m.getResto(0), muestra.resto0, muestra.linea);
    }
    assert.equal(m.toLinea(), muestra.linea, 'escribir lo leído da la misma línea');
  }
});

test('un mensaje se escribe como línea y el último campo puede llevar la barra', () => {
  assert.equal(new Mensaje('MOVE', 3, 4).toLinea(), 'MOVE|3|4');
  assert.equal(new Mensaje('PASS').toLinea(), 'PASS');
  assert.equal(new Mensaje('DEAD', '').toLinea(), 'DEAD|');
  assert.equal(P.escribir('CHAT', 'hola | adiós'), 'CHAT|hola | adiós');
  assert.equal(`${new Mensaje('PING')}`, 'PING');
  const m = Mensaje.parsear('CHAT|a|b|c');
  assert.equal(m.getResto(0), 'a|b|c');
  assert.equal(m.getResto(1), 'b|c');
});

test('no deja crear mensajes mal hechos', () => {
  assert.throws(() => new Mensaje('NOEXISTE'), /desconocido/);
  assert.throws(() => new Mensaje('MOVE', 'a|b', 'c'), /no es el último/);
  assert.throws(() => new Mensaje('CHAT', 'dos\nlíneas'), /salto de línea/);
  assert.throws(() => new Mensaje('CHAT', 'dos\rlíneas'), /salto de línea/);
  assert.throws(() => new Mensaje('CHAT', null), /nulo/);
  assert.throws(() => new Mensaje('CHAT', undefined), /nulo/);
  assert.throws(() => Mensaje.parsear(''), /desconocido/);
  assert.throws(() => Mensaje.parsear('move|1|2'), /desconocido/);
  assert.throws(() => Mensaje.parsear('|1'), /desconocido/);
});

test('un mensaje no se puede cambiar una vez creado', () => {
  const m = Mensaje.parsear('MOVED|NEGRA|3|4');
  assert.throws(() => { m.nuevo = 1; }, TypeError);
  assert.equal(m.nuevo, undefined);
});

test('pedir un campo que no existe da un error claro', () => {
  const m = Mensaje.parsear('MOVED|NEGRA|3|4');
  assert.throws(() => m.getCampo(3), /no tiene el campo 3 \(tiene 3\)/);
  assert.throws(() => m.getCampo(-1), /no tiene el campo/);
  assert.throws(() => m.getCampo(1.5), /no tiene el campo/);
  assert.throws(() => m.getResto(3), /no tiene el campo/);
  assert.throws(() => Mensaje.parsear('PASS').getCampo(0), /no tiene el campo 0 \(tiene 0\)/);
});

test('los números son estrictos: "12abc" no es un entero', () => {
  const m = Mensaje.parsear('INFO|12|-3|+4|12abc||7.5|-0.5|7,5|1e3|.5');
  assert.equal(m.getEntero(0), 12);
  assert.equal(m.getEntero(1), -3);
  assert.equal(m.getEntero(2), 4);
  assert.throws(() => m.getEntero(3), /no es un entero/);
  assert.throws(() => m.getEntero(4), /no es un entero/);
  assert.equal(m.getDecimal(5), 7.5);
  assert.equal(m.getDecimal(6), -0.5);
  assert.equal(m.getDecimal(0), 12);
  assert.throws(() => m.getDecimal(7), /no es un decimal/);
  assert.throws(() => m.getDecimal(8), /no es un decimal/);
  assert.throws(() => m.getDecimal(9), /no es un decimal/);
});

test('las listas separan elementos con ; y datos con , y conservan los vacíos', () => {
  assert.deepEqual(P.separarLista(''), []);
  assert.deepEqual(P.separarLista('ana,SALA;luis,JUGANDO'), [['ana', 'SALA'], ['luis', 'JUGANDO']]);
  assert.deepEqual(P.separarLista('1,ana,,9'), [['1', 'ana', '', '9']]);
  assert.deepEqual(Mensaje.parsear('PLAYERS|').getLista(0), []);
  assert.equal(P.unirLista([['1', 'ana', 'luis'], ['2', 'eva', '']]), '1,ana,luis;2,eva,');
  assert.equal(P.unirLista([]), '');
  assert.deepEqual(P.separarLista(P.unirLista([['a', ''], ['', 'b']])), [['a', ''], ['', 'b']]);
  assert.throws(() => P.unirLista([[]]), /no tiene datos/);
  for (const malo of ['a|b', 'a;b', 'a,b', 'a\nb', 'a\rb']) {
    assert.throws(() => P.unirLista([[malo]]), /no válido/, malo);
  }
});

test('los decimales llevan siempre punto y un decimal', () => {
  assert.equal(P.formatearDecimal(7.5), '7.5');
  assert.equal(P.formatearDecimal(0), '0.0');
  assert.equal(P.formatearDecimal(6), '6.0');
});

test('un nombre vale con 1 a 20 letras, números o guion bajo (también ñ y tildes)', () => {
  for (const bueno of ['a', 'ana_2', 'Ñandú', 'José', 'x'.repeat(20), '2026']) {
    assert.equal(P.esNombreValido(bueno), true, bueno);
  }
  for (const malo of ['', 'x'.repeat(21), 'con espacio', 'a|b', 'a,b', 'a;b', 'a-b', 'a\n', null, undefined, 5]) {
    assert.equal(P.esNombreValido(malo), false, String(malo));
  }
});

test('opuesto cambia el color y deja VACIA como está', () => {
  assert.equal(P.opuesto('NEGRA'), 'BLANCA');
  assert.equal(P.opuesto('BLANCA'), 'NEGRA');
  assert.equal(P.opuesto('VACIA'), 'VACIA');
});

test('leerSaludo: versión y capacidades', () => {
  const s = P.leerSaludo(Mensaje.parsear('HELLO|2|RELOJ,RECONEXION,DESHACER'));
  assert.deepEqual(s, { version: 2, capacidades: ['RELOJ', 'RECONEXION', 'DESHACER'] });
  assert.deepEqual(P.leerSaludo(Mensaje.parsear('HELLO|2|')).capacidades, []);
  assert.deepEqual(P.leerSaludo(Mensaje.parsear('HELLO|2')).capacidades, []);
});

test('leerJugadores y leerPartidas', () => {
  assert.deepEqual(P.leerJugadores(Mensaje.parsear('PLAYERS|ana,SALA;luis,JUGANDO')),
    [{ nombre: 'ana', estado: 'SALA' }, { nombre: 'luis', estado: 'JUGANDO' }]);
  assert.deepEqual(P.leerJugadores(Mensaje.parsear('PLAYERS|')), []);

  const partidas = P.leerPartidas(Mensaje.parsear(
    'GAMES|1,ana,,9,ESPERANDO,600,30,3,0;2,luis,eva,19,JUGANDO,0,0,0,4;3,a,b,13,RECUENTO'));
  assert.deepEqual(partidas[0], { id: 1, negras: 'ana', blancas: '', tamano: 9, estado: 'ESPERANDO',
    principalS: 600, byoyomiS: 30, periodos: 3, handicap: 0 });
  assert.equal(partidas[1].handicap, 4);
  assert.equal(partidas[1].tamano, 19);
  // Sin los campos de tiempo y hándicap (servidores antiguos): todo a 0
  assert.deepEqual(partidas[2], { id: 3, negras: 'a', blancas: 'b', tamano: 13, estado: 'RECUENTO',
    principalS: 0, byoyomiS: 0, periodos: 0, handicap: 0 });
});

test('leerInicio (START), con y sin el campo de hándicap', () => {
  assert.deepEqual(P.leerInicio(Mensaje.parsear('START|7|9|7.5|ana|luis|NEGRA|600|30|3|0')),
    { id: 7, tamano: 9, komi: 7.5, negras: 'ana', blancas: 'luis', papel: 'NEGRA',
      principalS: 600, byoyomiS: 30, periodos: 3, handicap: 0 });
  assert.equal(P.leerInicio(Mensaje.parsear('START|7|19|0.5|ana|luis|ESPECTADOR|0|0|0|5')).handicap, 5);
  assert.equal(P.leerInicio(Mensaje.parsear('START|7|19|0.5|ana|luis|BLANCA|0|0|0')).handicap, 0);
});

test('leerReto (CHALLENGE que recibe el retado)', () => {
  assert.deepEqual(P.leerReto(Mensaje.parsear('CHALLENGE|ana|13|6.5|BLANCA|300|20|5|2')),
    { retador: 'ana', tamano: 13, komi: 6.5, color: 'BLANCA', principalS: 300, byoyomiS: 20, periodos: 5,
      handicap: 2 });
  assert.equal(P.leerReto(Mensaje.parsear('CHALLENGE|ana|9|7.5|AZAR')).handicap, 0);
});

test('leerReloj (CLOCK), leerMuertas (DEAD) y leerFinal (GAME_OVER)', () => {
  assert.deepEqual(P.leerReloj(Mensaje.parsear('CLOCK|NEGRA|598000|3|598000|600000|3|30000')),
    { enMarcha: 'NEGRA', negras: [598000, 3, 598000], blancas: [600000, 3, 30000] });
  assert.deepEqual(P.leerMuertas(Mensaje.parsear('DEAD|3,4;5,6')), [{ x: 3, y: 4 }, { x: 5, y: 6 }]);
  assert.deepEqual(P.leerMuertas(Mensaje.parsear('DEAD|')), []);
  assert.deepEqual(P.leerFinal(Mensaje.parsear('GAME_OVER|BLANCA|PUNTOS|40.0|47.5')),
    { ganador: 'BLANCA', motivo: 'PUNTOS', puntosNegras: 40, puntosBlancas: 47.5 });
  assert.equal(P.leerFinal(Mensaje.parsear('GAME_OVER|VACIA|PUNTOS|7.5|7.5')).ganador, 'VACIA');
});

test('leerEstadisticas (STATS) y leerRanking (RANKING)', () => {
  assert.deepEqual(P.leerEstadisticas(Mensaje.parsear('STATS|10|6|3|1|1532')),
    { partidas: 10, ganadas: 6, perdidas: 3, empatadas: 1, elo: 1532 });
  assert.deepEqual(P.leerRanking(Mensaje.parsear('RANKING|ana,12,8,1600;luis,9,3,1450')),
    [{ nombre: 'ana', partidas: 12, ganadas: 8, elo: 1600 }, { nombre: 'luis', partidas: 9, ganadas: 3, elo: 1450 }]);
  assert.deepEqual(P.leerRanking(Mensaje.parsear('RANKING|')), []);
});

test('leerHistorial (HISTORY): las partidas con y sin puntos ni Elo, y la lista vacía', () => {
  const [porPuntos, porAbandono] = P.leerHistorial(Mensaje.parsear(
    'HISTORY|5,2026-11-02T15:48:49,9,NEGRA,luis,NEGRA,PUNTOS,12.0,8.5,80,1210,16;'
    + '4,2026-11-01T09:05:00,19,BLANCA,,NEGRA,ABANDONO,,,12,,'));
  assert.deepEqual(porPuntos, { id: 5, fecha: '2026-11-02T15:48:49', tamano: 9, miColor: 'NEGRA', rival: 'luis',
    ganador: 'NEGRA', motivo: 'PUNTOS', puntosNegras: 12, puntosBlancas: 8.5, movimientos: 80, elo: 1210,
    cambioElo: 16 });
  assert.deepEqual(porAbandono, { id: 4, fecha: '2026-11-01T09:05:00', tamano: 19, miColor: 'BLANCA', rival: '',
    ganador: 'NEGRA', motivo: 'ABANDONO', puntosNegras: null, puntosBlancas: null, movimientos: 12, elo: null,
    cambioElo: null });
  assert.deepEqual(P.leerHistorial(Mensaje.parsear('HISTORY|')), []);
});

test('leerRepeticion (REPLAY): con hándicap, sin hándicap y sin puntos, y sin movimientos', () => {
  const r = P.leerRepeticion(Mensaje.parsear(
    'REPLAY|7|2026-11-02T15:48:49|9|0.5|ana|luis|NEGRA|PUNTOS|12.0|8.5|BLANCA,JUGADA,2,2,0,3200;'
    + 'NEGRA,PASE,,,0,100;BLANCA,ABANDONO,,,0,65000|2'));
  assert.deepEqual(r.movimientos, [
    { color: 'BLANCA', tipo: 'JUGADA', x: 2, y: 2, capturas: 0, tiempoMs: 3200 },
    { color: 'NEGRA', tipo: 'PASE', x: null, y: null, capturas: 0, tiempoMs: 100 },
    { color: 'BLANCA', tipo: 'ABANDONO', x: null, y: null, capturas: 0, tiempoMs: 65000 }]);
  assert.deepEqual({ ...r, movimientos: undefined }, { id: 7, fecha: '2026-11-02T15:48:49', tamano: 9, komi: 0.5,
    negras: 'ana', blancas: 'luis', ganador: 'NEGRA', motivo: 'PUNTOS', puntosNegras: 12, puntosBlancas: 8.5,
    handicap: 2, movimientos: undefined });
  const antigua = P.leerRepeticion(Mensaje.parsear('REPLAY|8|2026-11-03T08:00:00|13|6.5|||BLANCA|ABANDONO|||NEGRA,ABANDONO,,,0,0'));
  assert.equal(antigua.handicap, 0);
  assert.equal(antigua.puntosNegras, null);
  assert.equal(antigua.negras, '');
  assert.deepEqual(P.leerRepeticion(Mensaje.parsear('REPLAY|9|2026-11-03T08:00:00|9|6.5|a|b|BLANCA|PUNTOS|0.0|7.5||0'))
    .movimientos, []);
});

test('leerRepeticion: un movimiento mal escrito lanza un Error', () => {
  const con = (movimientos) => Mensaje.parsear(`REPLAY|9|2026-11-03T08:00:00|9|6.5|a|b|BLANCA|PUNTOS|||${movimientos}|0`);
  for (const malo of ['NEGRA,JUGADA,1,1,0', 'NEGRA,SALTO,1,1,0,0', 'VACIA,PASE,,,0,0', 'NEGRA,JUGADA,,1,0,0',
    'NEGRA,JUGADA,a,1,0,0', 'NEGRA,PASE,,,x,0', 'NEGRA,PASE,,,0,']) {
    assert.throws(() => P.leerRepeticion(con(malo)), Error, malo);
  }
});

test('cruce con Java: los HISTORY y REPLAY de muestra se leen sin errores', () => {
  const muestras = cruce.muestras.map((m) => m.linea);
  assert.ok(muestras.some((l) => l.startsWith('HISTORY|5,')));
  for (const linea of muestras.filter((l) => l.startsWith('HISTORY|'))) {
    P.leerHistorial(Mensaje.parsear(linea));
  }
  const replays = muestras.filter((l) => l.startsWith('REPLAY|'));
  assert.equal(replays.length, 2);
  assert.equal(P.leerRepeticion(Mensaje.parsear(replays[0])).handicap, 2);
  assert.equal(P.leerRepeticion(Mensaje.parsear(replays[1])).handicap, 0);   // sin el campo, sin hándicap
});
