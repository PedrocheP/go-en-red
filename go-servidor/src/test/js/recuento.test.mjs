// Tests de recuento.js: casos a mano y el cruce con ScoreCalculator de Java (recuentos-cruce.json).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import { Partida } from '../../main/resources/web/reglas.js';
import * as C from '../../main/resources/web/recuento.js';

const cruce = JSON.parse(readFileSync(new URL('./recuentos-cruce.json', import.meta.url), 'utf8'));
const COLORES = { X: 'NEGRA', O: 'BLANCA', '.': 'VACIA' };

/** Un tablero de solo lectura sacado del texto fila a fila (X negra, O blanca, . vacía). */
function tableroDe(texto, tamano) {
  return { tamano, get: (x, y) => COLORES[texto[y * tamano + x]] };
}

/** El territorio como texto fila a fila: X de las negras, O de las blancas, . de nadie. */
function territorioComoTexto(casillas, tamano) {
  const letras = new Array(tamano * tamano).fill('.');
  for (const { x, y, dueno } of casillas) {
    letras[y * tamano + x] = dueno === 'NEGRA' ? 'X' : 'O';
  }
  return letras.join('');
}

test('cruce con Java: territorio y puntos de todos los recuentos de recuentos-cruce.json', () => {
  assert.ok(cruce.recuentos.length >= 25);
  for (const [i, r] of cruce.recuentos.entries()) {
    const tablero = tableroDe(r.tablero, r.tamano);
    const muertas = r.muertas.map(([x, y]) => ({ x, y }));
    assert.equal(territorioComoTexto(C.territorio(tablero, muertas), r.tamano), r.territorio, `recuento ${i}: territorio`);
    assert.deepEqual(C.puntuacion(tablero, muertas, r.komi), { negras: r.negras, blancas: r.blancas }, `recuento ${i}: puntos`);
  }
});

test('tablero vacío: nadie tiene territorio y las blancas solo tienen el komi', () => {
  const partida = new Partida(9, 6.5);
  assert.deepEqual(C.territorio(partida), []);
  assert.deepEqual(C.puntuacion(partida, [], 6.5), { negras: 0, blancas: 6.5 });
});

test('una sola piedra: todo el tablero es suyo; quitándola por muerta, vuelve a ser de nadie', () => {
  const partida = new Partida(5, 0.5);
  partida.jugar('NEGRA', 2, 2);
  assert.equal(C.territorio(partida).length, 24);
  assert.ok(C.territorio(partida).every((c) => c.dueno === 'NEGRA'));
  assert.deepEqual(C.puntuacion(partida, [], 0.5), { negras: 25, blancas: 0.5 });
  assert.deepEqual(C.puntuacion(partida, [{ x: 2, y: 2 }], 0.5), { negras: 0, blancas: 0.5 });
  assert.deepEqual(C.territorio(partida, [{ x: 2, y: 2 }]), []);
});

test('el territorio sale fila a fila y las marcas fuera del tablero o en vacías no cuentan', () => {
  // . . .
  // O O O    la fila de en medio separa dos regiones, las dos de las blancas
  // . . .
  const fila = tableroDe('...OOO...', 3);
  assert.deepEqual(C.territorio(fila).map(({ x, y }) => [x, y]), [[0, 0], [1, 0], [2, 0], [0, 2], [1, 2], [2, 2]]);
  assert.deepEqual(C.puntuacion(fila, [{ x: 7, y: 0 }, { x: -1, y: 1 }, { x: 0, y: 0 }, { x: 1.5, y: 1 }], 0),
    { negras: 0, blancas: 9 });
});

test('una región que toca a los dos colores es neutral; las demás son de su dueño', () => {
  // . X . O .   la del medio toca a X y a O: de nadie; las de los extremos, de cada uno
  const linea = tableroDe('.X.O.', 5);
  const territorio = { tamano: 5, get: (x, y) => (y === 0 ? linea.get(x, 0) : 'VACIA') };
  assert.deepEqual(C.territorio(territorio), []);   // en 5x5 todo está unido por abajo: neutral
  const sola = { tamano: 5, get: (x) => linea.get(x, 0) };   // las 5 filas iguales: columnas separadas
  const duenos = C.territorio(sola);
  assert.ok(duenos.filter((c) => c.x === 0).every((c) => c.dueno === 'NEGRA'));
  assert.ok(duenos.filter((c) => c.x === 4).every((c) => c.dueno === 'BLANCA'));
  assert.ok(!duenos.some((c) => c.x === 2));
  assert.equal(duenos.length, 10);
  assert.deepEqual(C.puntuacion(sola, [], 0.5), { negras: 10, blancas: 10.5 });
});

test('clave: "x,y"', () => {
  assert.equal(C.clave(3, 14), '3,14');
});
