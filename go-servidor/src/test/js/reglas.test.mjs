// Tests de reglas.js: casos a mano y el cruce con GoRules de Java (partidas-cruce.json).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import * as R from '../../main/resources/web/reglas.js';

const { Partida } = R;
const cruce = JSON.parse(readFileSync(new URL('./partidas-cruce.json', import.meta.url), 'utf8'));

/** Hace esas jugadas ([color, x, y]) en orden y devuelve el resultado de cada una. */
function jugadas(partida, ...pasos) {
  const resultados = [];
  for (const [color, x, y] of pasos) {
    resultados.push(partida.jugar(color, x, y));
  }
  return resultados;
}

function comparaEstado(partida, esperado, contexto) {
  assert.equal(partida.aTexto(), esperado.tablero, `${contexto}: tablero`);
  assert.equal(partida.turno, esperado.turno, `${contexto}: turno`);
  assert.equal(partida.fase, esperado.fase, `${contexto}: fase`);
  assert.equal(partida.capturas('NEGRA'), esperado.capturasNegras, `${contexto}: capturas de las negras`);
  assert.equal(partida.capturas('BLANCA'), esperado.capturasBlancas, `${contexto}: capturas de las blancas`);
  assert.equal(partida.pasesConsecutivos, esperado.pases, `${contexto}: pases`);
  assert.equal(partida.numeroJugada, esperado.numero, `${contexto}: número de jugada`);
  const ultima = partida.ultimaJugada === null ? null : [partida.ultimaJugada.x, partida.ultimaJugada.y];
  assert.deepEqual(ultima, esperado.ultima, `${contexto}: última jugada`);
  assert.equal(partida.ganador, esperado.ganador, `${contexto}: ganador`);
}

function ordenadas(casillas) {
  return casillas.map(({ x, y }) => [x, y]).sort((a, b) => a[1] - b[1] || a[0] - b[0]);
}

test('cruce con Java: todas las partidas de partidas-cruce.json dan lo mismo que GoRules', () => {
  assert.ok(cruce.partidas.length > 30);
  let pasos = 0;
  for (const esperada of cruce.partidas) {
    const partida = new Partida(esperada.tamano, esperada.komi, esperada.handicap);
    comparaEstado(partida, esperada.inicial, `${esperada.nombre}, al empezar`);
    esperada.pasos.forEach((paso, i) => {
      const contexto = `${esperada.nombre}, paso ${i + 1} (${paso.accion})`;
      let resultado;
      switch (paso.accion) {
        case 'JUGADA':
          resultado = partida.jugar(paso.color, paso.x, paso.y);
          break;
        case 'PASE':
          resultado = partida.pasar(paso.color);
          break;
        case 'REANUDAR':
          resultado = partida.reanudar();
          break;
        case 'ABANDONO':
          resultado = partida.abandonar(paso.color);
          break;
        case 'DESHACER':
          resultado = { valida: partida.deshacer() };
          break;
        default:
          assert.fail(`${contexto}: acción desconocida`);
      }
      assert.equal(resultado.valida, paso.valida, `${contexto}: valida`);
      assert.equal(resultado.motivo ?? null, paso.motivo, `${contexto}: motivo`);
      if (paso.accion === 'JUGADA' && paso.valida) {
        assert.deepEqual(ordenadas(resultado.capturadas), paso.capturadas, `${contexto}: capturadas`);
      }
      comparaEstado(partida, paso.estado, contexto);
      pasos++;
    });
  }
  assert.ok(pasos > 500, `solo se han comparado ${pasos} pasos`);
});

test('el cruce con Java cubre todos los motivos, las capturas, el ko, el recuento y el hándicap', () => {
  const pasos = cruce.partidas.flatMap((p) => p.pasos);
  const motivos = new Set(pasos.map((p) => p.motivo).filter((m) => m !== null));
  for (const motivo of [R.MOTIVO_KO, R.MOTIVO_SUICIDIO, R.MOTIVO_CASILLA_OCUPADA, R.MOTIVO_NO_ES_TU_TURNO,
    R.MOTIVO_FUERA_DEL_TABLERO, R.MOTIVO_PARTIDA_NO_EN_JUEGO]) {
    assert.ok(motivos.has(motivo), `falta ${motivo}`);
  }
  assert.ok(pasos.some((p) => p.capturadas?.length >= 2), 'faltan capturas de varias piedras');
  assert.ok(pasos.some((p) => p.estado.fase === 'RECUENTO'));
  assert.ok(pasos.some((p) => p.estado.fase === 'TERMINADA'));
  assert.ok(pasos.some((p) => p.accion === 'DESHACER' && p.valida));
  assert.ok(cruce.partidas.some((p) => p.handicap === 9 && p.tamano === 19));
});

test('un tablero nuevo está vacío, empiezan las negras y no hay nada que deshacer', () => {
  const p = new Partida(9, 6.5);
  assert.equal(p.aTexto(), '.'.repeat(81));
  assert.equal(p.turno, 'NEGRA');
  assert.equal(p.fase, 'JUGANDO');
  assert.equal(p.komi, 6.5);
  assert.equal(p.tamano, 9);
  assert.equal(p.handicap, 0);
  assert.equal(p.numeroJugada, 0);
  assert.equal(p.ultimaJugada, null);
  assert.equal(p.ganador, null);
  assert.equal(p.puedeDeshacer, false);
  assert.equal(p.deshacer(), false);
  assert.equal(p.get(0, 0), 'VACIA');
});

test('tamaños que no valen', () => {
  assert.throws(() => new Partida(1, 0.5), /Tamaño/);
  assert.throws(() => new Partida(20, 0.5), /Tamaño/);
  assert.throws(() => new Partida(9.5, 0.5), /Tamaño/);
  assert.throws(() => new Partida('9', 0.5), /Tamaño/);
  assert.ok(R.TAMANOS.every((t) => new Partida(t, 0.5).tamano === t));
});

test('jugar pone la piedra, cambia el turno y recuerda la última jugada', () => {
  const p = new Partida(9, 7.5);
  assert.deepEqual(p.jugar('NEGRA', 3, 4), { valida: true, capturadas: [] });
  assert.equal(p.get(3, 4), 'NEGRA');
  assert.equal(p.turno, 'BLANCA');
  assert.deepEqual(p.ultimaJugada, { x: 3, y: 4 });
  assert.equal(p.numeroJugada, 1);
  assert.equal(p.aTexto()[4 * 9 + 3], 'X');
});

test('las jugadas que no valen no cambian nada y dicen por qué', () => {
  const p = new Partida(9, 7.5);
  p.jugar('NEGRA', 4, 4);
  const antes = p.aTexto();
  assert.deepEqual(p.jugar('NEGRA', 0, 0), { valida: false, motivo: 'NO_ES_TU_TURNO' });
  assert.deepEqual(p.jugar('BLANCA', 4, 4), { valida: false, motivo: 'CASILLA_OCUPADA' });
  for (const [x, y] of [[-1, 0], [0, -1], [9, 0], [0, 9], [1.5, 2], [NaN, 2], [undefined, 2]]) {
    assert.deepEqual(p.jugar('BLANCA', x, y), { valida: false, motivo: 'FUERA_DEL_TABLERO' }, `${x},${y}`);
  }
  assert.equal(p.aTexto(), antes);
  assert.equal(p.turno, 'BLANCA');
  assert.equal(p.numeroJugada, 1);
  assert.equal(p.esLegal('BLANCA', 4, 4), false);
  assert.equal(p.esLegal('BLANCA', 5, 5), true);
  assert.equal(p.esLegal('NEGRA', 5, 5), false);
  assert.equal(p.porQueNoVale('BLANCA', 4, 4), R.MOTIVO_CASILLA_OCUPADA);
  assert.equal(p.porQueNoVale('BLANCA', 5, 5), null);
  assert.equal(p.porQueNoVale('NEGRA', 5, 5), R.MOTIVO_NO_ES_TU_TURNO);
});

test('captura de una piedra, de un grupo y en el borde', () => {
  const p = new Partida(9, 7.5);
  // Las blancas atrapan una piedra negra en el borde (0, 1): sus libertades son (0, 0), (0, 2) y (1, 1)
  jugadas(p, ['NEGRA', 0, 1], ['BLANCA', 0, 0], ['NEGRA', 8, 8], ['BLANCA', 0, 2], ['NEGRA', 7, 8]);
  const captura = p.jugar('BLANCA', 1, 1);
  assert.deepEqual(captura.capturadas, [{ x: 0, y: 1 }]);
  assert.equal(p.get(0, 1), 'VACIA');
  assert.equal(p.capturas('BLANCA'), 1);
  assert.equal(p.capturas('NEGRA'), 0);

  // Un grupo de dos piedras
  const q = new Partida(9, 7.5);
  jugadas(q, ['NEGRA', 4, 4], ['BLANCA', 4, 3], ['NEGRA', 5, 4], ['BLANCA', 5, 3], ['NEGRA', 0, 0],
    ['BLANCA', 3, 4], ['NEGRA', 0, 1], ['BLANCA', 6, 4], ['NEGRA', 0, 2], ['BLANCA', 4, 5]);
  const grupo = q.jugar('NEGRA', 0, 3);
  assert.equal(grupo.valida, true);
  const ultima = q.jugar('BLANCA', 5, 5);
  assert.deepEqual(ordenadas(ultima.capturadas), [[4, 4], [5, 4]]);
  assert.equal(q.capturas('BLANCA'), 2);
});

test('el suicidio no vale, salvo que capture', () => {
  const p = new Partida(9, 7.5);
  jugadas(p, ['NEGRA', 1, 0], ['BLANCA', 8, 8], ['NEGRA', 0, 1]);
  assert.deepEqual(p.jugar('BLANCA', 0, 0), { valida: false, motivo: 'SUICIDIO' });
  assert.equal(p.get(0, 0), 'VACIA');

  // Ahora el mismo punto es válido porque captura: las negras (1, 0) y (0, 1) tienen su última libertad en (0, 0)
  const q = new Partida(9, 7.5);
  jugadas(q, ['NEGRA', 1, 0], ['BLANCA', 2, 0], ['NEGRA', 8, 8], ['BLANCA', 1, 1], ['NEGRA', 7, 8]);
  const r = q.jugar('BLANCA', 0, 0);   // la esquina solo tiene como libertad (0, 1), pero captura (1, 0)
  assert.equal(r.valida, true);
  assert.deepEqual(r.capturadas, [{ x: 1, y: 0 }]);
});

test('el ko: no se puede repetir la posición, pero sí después de jugar en otro sitio', () => {
  const p = new Partida(9, 6.5);
  jugadas(p, ['NEGRA', 3, 2], ['BLANCA', 4, 2], ['NEGRA', 2, 3], ['BLANCA', 4, 4], ['NEGRA', 3, 4],
    ['BLANCA', 5, 3], ['NEGRA', 0, 0], ['BLANCA', 3, 3]);
  const captura = p.jugar('NEGRA', 4, 3);
  assert.deepEqual(captura.capturadas, [{ x: 3, y: 3 }]);
  assert.deepEqual(p.jugar('BLANCA', 3, 3), { valida: false, motivo: 'KO' });
  assert.equal(p.esLegal('BLANCA', 3, 3), false);
  assert.equal(p.turno, 'BLANCA', 'una jugada rechazada no gasta el turno');

  jugadas(p, ['BLANCA', 8, 8], ['NEGRA', 8, 0]);
  assert.equal(p.jugar('BLANCA', 3, 3).valida, true, 'la posición ya es otra');
});

test('deshacer vuelve a la posición anterior, también con el ko, las capturas y los pases', () => {
  const p = new Partida(9, 6.5);
  jugadas(p, ['NEGRA', 3, 2], ['BLANCA', 4, 2], ['NEGRA', 2, 3], ['BLANCA', 4, 4], ['NEGRA', 3, 4],
    ['BLANCA', 5, 3], ['NEGRA', 0, 0], ['BLANCA', 3, 3]);
  const antes = p.aTexto();
  p.jugar('NEGRA', 4, 3);
  assert.equal(p.capturas('NEGRA'), 1);
  assert.equal(p.puedeDeshacer, true);

  assert.equal(p.deshacer(), true);
  assert.equal(p.aTexto(), antes);
  assert.equal(p.capturas('NEGRA'), 0);
  assert.equal(p.turno, 'NEGRA');
  assert.deepEqual(p.ultimaJugada, { x: 3, y: 3 });
  assert.equal(p.numeroJugada, 8);
  // Al volver atrás, la posición con la captura deja de estar en el historial: se puede repetir
  assert.equal(p.jugar('NEGRA', 4, 3).valida, true);
  assert.equal(p.jugar('BLANCA', 3, 3).motivo, 'KO');

  // Un pase también se deshace, incluso el que lleva al recuento
  const q = new Partida(9, 6.5);
  q.jugar('NEGRA', 4, 4);
  q.pasar('BLANCA');
  q.pasar('NEGRA');
  assert.equal(q.fase, 'RECUENTO');
  assert.equal(q.deshacer(), true);
  assert.equal(q.fase, 'JUGANDO');
  assert.equal(q.pasesConsecutivos, 1);
  assert.equal(q.turno, 'NEGRA');
  assert.equal(q.deshacer(), true);
  assert.equal(q.turno, 'BLANCA');
  assert.equal(q.deshacer(), true);
  assert.equal(q.aTexto(), '.'.repeat(81));
  assert.equal(q.deshacer(), false);
});

test('dos pases seguidos llevan al recuento; en el recuento no se juega, y se puede reanudar', () => {
  const p = new Partida(9, 6.5);
  assert.deepEqual(p.pasar('BLANCA'), { valida: false, motivo: 'NO_ES_TU_TURNO' });
  assert.deepEqual(p.pasar('NEGRA'), { valida: true });
  assert.equal(p.fase, 'JUGANDO');
  assert.equal(p.ultimaJugada, null);
  assert.deepEqual(p.pasar('BLANCA'), { valida: true });
  assert.equal(p.fase, 'RECUENTO');
  assert.deepEqual(p.jugar('NEGRA', 4, 4), { valida: false, motivo: 'PARTIDA_NO_EN_JUEGO' });
  assert.deepEqual(p.pasar('NEGRA'), { valida: false, motivo: 'PARTIDA_NO_EN_JUEGO' });
  assert.deepEqual(p.reanudar(), { valida: true });
  assert.equal(p.fase, 'JUGANDO');
  assert.equal(p.pasesConsecutivos, 0);
  assert.deepEqual(p.reanudar(), { valida: false, motivo: 'PARTIDA_NO_EN_JUEGO' });
  // Un pase entre jugadas no lleva al recuento
  p.jugar('NEGRA', 4, 4);
  p.pasar('BLANCA');
  p.jugar('NEGRA', 5, 5);
  assert.equal(p.fase, 'JUGANDO');
});

test('abandonar se puede en cualquier momento y gana el rival; terminar cierra la partida', () => {
  const p = new Partida(9, 6.5);
  assert.deepEqual(p.abandonar('VACIA'), { valida: false, motivo: 'NO_ES_TU_TURNO' });
  assert.deepEqual(p.abandonar('BLANCA'), { valida: true });   // fuera de turno
  assert.equal(p.fase, 'TERMINADA');
  assert.equal(p.ganador, 'NEGRA');
  assert.deepEqual(p.abandonar('NEGRA'), { valida: false, motivo: 'PARTIDA_NO_EN_JUEGO' });
  assert.equal(p.jugar('NEGRA', 0, 0).motivo, 'PARTIDA_NO_EN_JUEGO');

  const q = new Partida(9, 6.5);
  q.terminar('VACIA');
  assert.equal(q.fase, 'TERMINADA');
  assert.equal(q.ganador, 'VACIA');
});

test('hándicap: dónde van las piedras (como HandicapTest de Java)', () => {
  const claves = (casillas) => casillas.map(({ x, y }) => `${x},${y}`);
  assert.deepEqual(R.casillasHandicap(19, 0), []);
  assert.deepEqual(claves(R.casillasHandicap(19, 2)), ['15,3', '3,15']);
  assert.deepEqual(claves(R.casillasHandicap(19, 4)), ['15,3', '3,15', '15,15', '3,3']);
  assert.deepEqual(claves(R.casillasHandicap(9, 2)), ['6,2', '2,6']);
  assert.ok(claves(R.casillasHandicap(9, 9)).includes('4,4'));
  for (const [piedras, centro] of [[5, true], [6, false], [7, true], [8, false], [9, true]]) {
    assert.equal(claves(R.casillasHandicap(19, piedras)).includes('9,9'), centro, `${piedras} piedras`);
  }
  assert.ok(claves(R.casillasHandicap(19, 6)).includes('3,9') && claves(R.casillasHandicap(19, 6)).includes('15,9'));
  for (const tamano of R.TAMANOS) {
    for (let piedras = R.HANDICAP_MINIMO; piedras <= R.HANDICAP_MAXIMO; piedras++) {
      const casillas = claves(R.casillasHandicap(tamano, piedras));
      assert.equal(casillas.length, piedras);
      assert.equal(new Set(casillas).size, piedras, 'sin repetir');
    }
  }
});

test('hándicap: 0 o de 2 a 9 piedras', () => {
  assert.equal(R.esHandicapValido(0), true);
  assert.equal(R.esHandicapValido(2), true);
  assert.equal(R.esHandicapValido(9), true);
  for (const malo of [1, 10, -2, 2.5, '3', null, undefined]) {
    assert.equal(R.esHandicapValido(malo), false, String(malo));
  }
  assert.throws(() => R.casillasHandicap(19, 1), /hándicap/);
  assert.throws(() => R.casillasHandicap(19, 10), /hándicap/);
  assert.throws(() => new Partida(9, 0.5, 1), /hándicap/);
});

test('una partida con hándicap empieza con las piedras puestas y juegan las blancas', () => {
  const p = new Partida(9, 0.5, 3);
  assert.equal(p.handicap, 3);
  assert.equal(p.turno, 'BLANCA');
  assert.equal(p.get(6, 2), 'NEGRA');
  assert.equal(p.get(2, 6), 'NEGRA');
  assert.equal(p.get(6, 6), 'NEGRA');
  assert.equal(p.get(2, 2), 'VACIA');
  assert.equal(p.numeroJugada, 0);
  assert.equal(p.jugar('NEGRA', 4, 4).motivo, 'NO_ES_TU_TURNO');
  assert.equal(p.jugar('BLANCA', 6, 2).motivo, 'CASILLA_OCUPADA');
  assert.equal(p.jugar('BLANCA', 4, 4).valida, true);
  assert.equal(p.deshacer(), true);
  assert.equal(p.get(6, 2), 'NEGRA', 'deshacer no quita las piedras de ventaja');
  assert.equal(p.turno, 'BLANCA');
});
