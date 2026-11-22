// Tests de repeticion.js: casos a mano y el cruce con ReproductorPartida de Java (repeticiones-cruce.json).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import { Mensaje, leerRepeticion } from '../../main/resources/web/protocolo.js';
import * as R from '../../main/resources/web/repeticion.js';

const cruce = JSON.parse(readFileSync(new URL('./repeticiones-cruce.json', import.meta.url), 'utf8'));

/** Una repetición a partir de la línea REPLAY. */
function repeticion(linea) {
  return new R.Repeticion(leerRepeticion(Mensaje.parsear(linea)));
}

const REPLAY_CORTO = 'REPLAY|7|2026-11-02T15:48:49|9|0.5|ana|luis|NEGRA|PUNTOS|12.0|8.5|BLANCA,JUGADA,2,2,0,3200;'
  + 'NEGRA,PASE,,,0,100;BLANCA,PASE,,,0,65000|2';

test('cruce con Java: la posición tras cada movimiento de todas las repeticiones de repeticiones-cruce.json', () => {
  assert.ok(cruce.repeticiones.length >= 7);
  for (const [i, caso] of cruce.repeticiones.entries()) {
    const r = repeticion(caso.linea);
    assert.equal(r.total, caso.estados.length - 1, `repetición ${i}: movimientos`);
    // Se recorre hacia delante, luego a saltos hacia atrás y de nuevo hacia delante: da igual por dónde se llegue
    const orden = [...caso.estados.keys(), ...[...caso.estados.keys()].reverse().filter((n) => n % 3 === 0),
      ...[...caso.estados.keys()].filter((n) => n % 5 === 0)];
    for (const n of orden) {
      const e = caso.estados[n];
      const p = r.partidaEn(n);
      const donde = `repetición ${i}, movimiento ${n}`;
      assert.equal(p.aTexto(), e.tablero, `${donde}: tablero`);
      assert.equal(p.turno, e.turno, `${donde}: turno`);
      assert.equal(p.fase, e.fase, `${donde}: fase`);
      assert.equal(p.capturas('NEGRA'), e.capturasNegras, `${donde}: capturas de las negras`);
      assert.equal(p.capturas('BLANCA'), e.capturasBlancas, `${donde}: capturas de las blancas`);
      assert.equal(p.pasesConsecutivos, e.pases, `${donde}: pases`);
      assert.equal(p.numeroJugada, e.numero, `${donde}: número de jugada`);
      assert.deepEqual(p.ultimaJugada === null ? null : [p.ultimaJugada.x, p.ultimaJugada.y], e.ultima,
        `${donde}: última jugada`);
      assert.equal(p.ganador, e.ganador, `${donde}: ganador`);
    }
  }
});

test('las repeticiones del cruce incluyen pases, recuentos reanudados y abandonos', () => {
  const lineas = cruce.repeticiones.map((c) => c.linea).join('\n');
  assert.match(lineas, /PASE/);
  assert.match(lineas, /ABANDONO/);
  assert.ok(cruce.repeticiones.some((c) => c.estados.some((e) => e.fase === 'RECUENTO')
    && c.estados.at(-1).fase !== 'RECUENTO'), 'falta un recuento que se reanuda');
});

test('partidaEn: 0 es el tablero con las piedras de ventaja; fuera de rango lanza un Error', () => {
  const r = repeticion(REPLAY_CORTO);
  assert.equal(r.total, 3);
  assert.equal(r.handicap, 2);
  assert.equal(r.partidaEn(0).turno, 'BLANCA');
  assert.equal(r.partidaEn(0).aTexto().split('X').length - 1, 2);
  assert.equal(r.partidaEn(3).fase, 'RECUENTO');
  for (const n of [-1, 4, 1.5, NaN, '1']) {
    assert.throws(() => r.partidaEn(n), /fuera de rango/, String(n));
  }
});

test('un movimiento que no es legal en ese orden lanza un Error al crearla', () => {
  assert.throws(() => repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|NEGRA|PUNTOS|||'
    + 'NEGRA,JUGADA,1,1,0,0;BLANCA,JUGADA,1,1,0,0|0'), /CASILLA_OCUPADA/);
  assert.throws(() => repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|NEGRA|PUNTOS|||'
    + 'BLANCA,JUGADA,1,1,0,0|0'), /NO_ES_TU_TURNO/);
  assert.throws(() => repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|NEGRA|PUNTOS|||NEGRA,JUGADA,9,1,0,0|0'),
    /FUERA_DEL_TABLERO/);
});

test('tras dos pases, otra jugada quiere decir que se reanudó el juego', () => {
  const r = repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|NEGRA|ABANDONO|||'
    + 'NEGRA,PASE,,,0,0;BLANCA,PASE,,,0,0;NEGRA,JUGADA,4,4,0,0;BLANCA,ABANDONO,,,0,0|0');
  assert.equal(r.partidaEn(2).fase, 'RECUENTO');
  assert.equal(r.partidaEn(3).fase, 'JUGANDO');
  assert.equal(r.partidaEn(3).get(4, 4), 'NEGRA');
  assert.equal(r.partidaEn(4).fase, 'TERMINADA');
  assert.equal(r.partidaEn(4).ganador, 'NEGRA');
});

test('describir: jugada con capturas, pase, abandono y desconexión; el principio según el hándicap', () => {
  const r = repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|BLANCA|ABANDONO|||'
    + 'NEGRA,JUGADA,3,4,0,3200;BLANCA,PASE,,,0,65000;NEGRA,ABANDONO,,,0,0|0');
  assert.deepEqual(r.describir(0), { texto: 'Tablero vacío. Empiezan las negras.', tiempo: '' });
  assert.deepEqual(r.describir(1), { texto: 'Negras en D5', tiempo: 'Pensó 3,2 s' });
  assert.deepEqual(r.describir(2), { texto: 'Blancas pasan', tiempo: 'Pensó 1 min 05 s' });
  assert.deepEqual(r.describir(3), { texto: 'Negras abandonan', tiempo: 'Pensó 0,0 s' });
  assert.equal(repeticion(REPLAY_CORTO).describir(0).texto, '2 piedras de ventaja. Empiezan las blancas.');
  assert.equal(repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|BLANCA|DESCONEXION|||NEGRA,ABANDONO,,,0,0|0')
    .describir(1).texto, 'Negras se desconectan');
  assert.throws(() => r.describir(4), /fuera de rango/);
  assert.throws(() => r.movimiento(0), /fuera de rango/);
  assert.equal(r.movimiento(1).x, 3);
});

test('describir: las capturas se cuentan como las guardó el servidor', () => {
  const r = repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|NEGRA|ABANDONO|||'
    + 'NEGRA,JUGADA,1,0,0,0;BLANCA,JUGADA,0,0,0,0;NEGRA,JUGADA,0,1,1,0|0');
  assert.equal(r.describir(3).texto, 'Negras en A8 · captura 1');
  assert.equal(r.partidaEn(3).capturas('NEGRA'), 1);
});

test('textoFinal, nombres, fecha y tiempo', () => {
  const r = repeticion(REPLAY_CORTO);
  assert.equal(r.textoFinal(), 'Ganan las negras por 3,5 puntos');
  assert.equal(r.nombreDe('NEGRA'), 'ana');
  assert.equal(r.nombreDe('BLANCA'), 'luis');
  assert.equal(r.fecha, '2026-11-02T15:48:49');
  assert.equal(r.komi, 0.5);
  assert.equal(r.tamano, 9);
  assert.equal(r.id, 7);
  const sinNombres = repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|||BLANCA|ABANDONO|||NEGRA,ABANDONO,,,0,0');
  assert.equal(sinNombres.nombreDe('NEGRA'), '—');
  assert.equal(sinNombres.textoFinal(), 'Ganan las blancas por abandono');
  assert.equal(repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|VACIA|PUNTOS|7.5|7.5||0').textoFinal(),
    'Empate a 7,5 puntos');
  assert.equal(repeticion('REPLAY|1|2026-11-02T15:48:49|9|6.5|a|b|BLANCA|PUNTOS|||').textoFinal(), 'Ganan las blancas');
  assert.equal(R.textoFecha('2026-11-02T15:48:49'), '02/11/2026 15:48');
  assert.equal(R.textoFecha('rara'), 'rara');
  assert.equal(R.textoTiempo(0), '0,0 s');
  assert.equal(R.textoTiempo(59999), '60,0 s');
  assert.equal(R.textoTiempo(60000), '1 min 00 s');
  assert.equal(R.textoTiempo(3725000), '62 min 05 s');
});

test('las velocidades van de la más lenta a la más rápida y la inicial es la normal', () => {
  const pausas = R.VELOCIDADES.map((v) => v.pausaMs);
  assert.deepEqual([...pausas].sort((a, b) => b - a), pausas);
  assert.equal(R.VELOCIDADES[R.VELOCIDAD_INICIAL].texto, 'Normal');
});
