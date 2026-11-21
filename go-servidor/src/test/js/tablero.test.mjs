// Tests de tablero.js: la geometría, las coordenadas y lo que hace con el ratón, el dedo y el teclado
// (con un canvas falso que apunta lo que se dibuja: Node no tiene DOM).
import assert from 'node:assert/strict';
import { test } from 'node:test';

import { Partida } from '../../main/resources/web/reglas.js';
import * as T from '../../main/resources/web/tablero.js';

const { Tablero, COMO } = T;
const CAJA = { left: 10, top: 20 };

/** Un canvas de `lado` píxeles que guarda sus oyentes y lo que se le pide dibujar. */
function lienzo(lado = 360) {
  const llamadas = [];
  const gradiente = { addColorStop() {} };
  const ctx = new Proxy({}, {
    get(objeto, nombre) {
      if (nombre in objeto) {
        return objeto[nombre];
      }
      return (...argumentos) => {
        llamadas.push([nombre, ...argumentos]);
        return nombre.startsWith('create') ? gradiente : undefined;
      };
    },
  });
  const oyentes = {};
  const canvas = {
    clientWidth: lado,
    width: 0,
    height: 0,
    getContext: () => ctx,
    addEventListener: (tipo, funcion) => {
      oyentes[tipo] = funcion;
    },
    getBoundingClientRect: () => CAJA,
    setPointerCapture() {},
  };
  const disparar = (tipo, evento = {}) => oyentes[tipo]({ preventDefault() {}, ...evento });
  const cuantas = (nombre) => llamadas.filter((l) => l[0] === nombre).length;
  return { canvas, llamadas, disparar, cuantas };
}

/** Un tablero de 9x9 de 360 px (paso 36, primera línea en 36) ya pintado, y lo que recibe alPulsar. */
function montado(vista = {}) {
  const l = lienzo();
  const pulsadas = [];
  let canceladas = 0;
  const tablero = new Tablero(l.canvas, {
    alPulsar: (x, y, como) => pulsadas.push([x, y, como]),
    alCancelar: () => {
      canceladas++;
    },
    ventana: { devicePixelRatio: 2 },
  });
  tablero.pintar({ partida: new Partida(9, 6.5), ...vista });
  /** El punto de la pantalla donde está la intersección (x, y). */
  const en = (x, y) => ({ clientX: CAJA.left + 36 + 36 * x, clientY: CAJA.top + 36 + 36 * y });
  return { ...l, tablero, pulsadas, en, canceladas: () => canceladas };
}

test('coordenada: letras sin la I y el 1 abajo', () => {
  assert.equal(T.coordenada(19, 0, 0), 'A19');
  assert.equal(T.coordenada(19, 8, 18), 'J1');
  assert.equal(T.coordenada(9, 3, 5), 'D4');
  assert.equal(T.LETRAS.length, 19);
  assert.ok(!T.LETRAS.includes('I'));
});

test('puntosEstrella: 5 en 9x9 y 13x13, 9 en 19x19, ninguno en tableros diminutos', () => {
  const ordenar = (puntos) => puntos.map(({ x, y }) => `${x},${y}`).sort();
  assert.deepEqual(ordenar(T.puntosEstrella(9)), ['2,2', '2,6', '4,4', '6,2', '6,6']);
  assert.deepEqual(ordenar(T.puntosEstrella(13)), ['3,3', '3,9', '6,6', '9,3', '9,9']);
  assert.equal(T.puntosEstrella(19).length, 9);
  assert.ok(T.puntosEstrella(19).some((p) => p.x === 3 && p.y === 9));
  assert.deepEqual(T.puntosEstrella(5), []);
});

test('geometria y casillaEn: la intersección más cercana; fuera del tablero, null', () => {
  const geo = T.geometria(360, 9, true);
  assert.equal(geo.paso, 36);
  assert.equal(geo.origen, 36);
  assert.equal(T.aPixel(geo, 8), 324);
  assert.ok(geo.radio < geo.paso / 2);
  assert.deepEqual(T.casillaEn(geo, 36, 36), { x: 0, y: 0 });
  assert.deepEqual(T.casillaEn(geo, 20, 20), { x: 0, y: 0 });     // medio paso fuera del borde todavía vale
  assert.deepEqual(T.casillaEn(geo, 36 + 36 * 3 + 17, 36 + 36 * 5 - 17), { x: 3, y: 5 });
  assert.equal(T.casillaEn(geo, 10, 100), null);
  assert.equal(T.casillaEn(geo, 100, 345), null);
  const sin = T.geometria(360, 19, false);
  assert.equal(sin.origen, sin.paso * 0.6);
  assert.ok(Math.abs(T.aPixel(sin, 18) + sin.origen - 360) < 1e-9);
});

test('moverCursor: empieza en el centro y no se sale', () => {
  assert.deepEqual(T.moverCursor(null, 'ArrowUp', 9), { x: 4, y: 4 });
  assert.deepEqual(T.moverCursor({ x: 4, y: 4 }, 'ArrowLeft', 9), { x: 3, y: 4 });
  assert.deepEqual(T.moverCursor({ x: 0, y: 0 }, 'ArrowUp', 9), { x: 0, y: 0 });
  assert.deepEqual(T.moverCursor({ x: 8, y: 8 }, 'ArrowDown', 9), { x: 8, y: 8 });
  assert.deepEqual(T.moverCursor({ x: 8, y: 2 }, 'ArrowRight', 9), { x: 8, y: 2 });
  assert.equal(T.moverCursor({ x: 1, y: 1 }, 'a', 9), null);
});

test('pintar: tamaño real según devicePixelRatio, coordenadas, piedras, muertas y territorio', () => {
  const l = lienzo();
  const tablero = new Tablero(l.canvas, { alPulsar() {}, ventana: { devicePixelRatio: 2 } });
  tablero.pintar();   // sin vista todavía: no hace nada
  assert.equal(l.llamadas.length, 0);
  const partida = new Partida(9, 6.5);
  partida.jugar('NEGRA', 2, 2);
  partida.jugar('BLANCA', 6, 6);
  tablero.pintar({ partida, coordenadas: true });
  assert.equal(l.canvas.width, 720);
  assert.equal(l.canvas.height, 720);
  assert.equal(l.cuantas('fillText'), 4 * 9);
  assert.deepEqual(l.llamadas.find((c) => c[0] === 'setTransform'), ['setTransform', 2, 0, 0, 2, 0, 0]);
  const arcosSinPiedras = 5;   // los puntos de referencia
  // Cada piedra: sombra y piedra; la última jugada, además, un aro
  assert.equal(l.cuantas('arc'), arcosSinPiedras + 2 * 2 + 1);

  l.llamadas.length = 0;
  tablero.pintar({ partida, coordenadas: false,
    recuento: { muertas: new Set(['6,6']), territorio: [{ x: 0, y: 0, dueno: 'NEGRA' }] } });
  assert.equal(l.cuantas('fillText'), 0);
  assert.equal(l.cuantas('fillRect') - 1, 1);   // la madera y un cuadradito de territorio
  // La muerta va sin sombra y sin aro (aunque sea la última): 5 + 2 + 1
  assert.equal(l.cuantas('arc'), arcosSinPiedras + 2 + 1);

  l.canvas.clientWidth = 150;   // en pequeño no caben las coordenadas
  l.llamadas.length = 0;
  tablero.pintar({ partida });
  assert.equal(l.cuantas('fillText'), 0);
  assert.equal(l.canvas.width, 300);
  l.canvas.clientWidth = 0;   // escondido: no se pinta
  l.llamadas.length = 0;
  tablero.pintar();
  assert.equal(l.llamadas.length, 0);
});

test('ratón: un clic juega donde se suelta; al pasar, se pregunta qué sombra enseñar', () => {
  const preguntadas = [];
  const m = montado({ sombra: (x, y) => {
    preguntadas.push([x, y]);
    return 'NEGRA';
  } });
  m.disparar('pointermove', { pointerType: 'mouse', ...m.en(3, 4) });
  assert.deepEqual(preguntadas.at(-1), [3, 4]);
  m.disparar('pointerdown', { pointerType: 'mouse', ...m.en(3, 4) });
  assert.deepEqual(m.pulsadas, []);   // el ratón juega al soltar
  m.disparar('pointerup', { pointerType: 'mouse', button: 0, ...m.en(3, 4) });
  assert.deepEqual(m.pulsadas, [[3, 4, COMO.RATON]]);
  m.disparar('pointerup', { pointerType: 'mouse', button: 2, ...m.en(3, 4) });   // botón derecho: nada
  m.disparar('pointerup', { pointerType: 'mouse', button: 0, clientX: 0, clientY: 0 });   // fuera: nada
  assert.equal(m.pulsadas.length, 1);
  preguntadas.length = 0;
  m.disparar('pointerleave', { pointerType: 'mouse' });
  m.tablero.pintar();
  assert.deepEqual(preguntadas, []);   // sin ratón encima, no hay sombra
});

test('dedo: tocar, arrastrar y soltar señala la casilla final; si se cancela, nada', () => {
  const m = montado();
  m.disparar('pointerdown', { pointerType: 'touch', pointerId: 7, ...m.en(1, 1) });
  m.disparar('pointermove', { pointerType: 'touch', pointerId: 7, ...m.en(2, 1) });
  m.disparar('pointermove', { pointerType: 'touch', pointerId: 8, ...m.en(5, 5) });   // otro dedo: no cuenta
  m.disparar('pointerup', { pointerType: 'touch', pointerId: 7, ...m.en(2, 1) });
  assert.deepEqual(m.pulsadas, [[2, 1, COMO.DEDO]]);
  // Soltar fuera del tablero: vale la última casilla por la que pasó
  m.disparar('pointerdown', { pointerType: 'touch', pointerId: 9, ...m.en(8, 8) });
  m.disparar('pointerup', { pointerType: 'touch', pointerId: 9, clientX: 1000, clientY: 1000 });
  assert.deepEqual(m.pulsadas.at(-1), [8, 8, COMO.DEDO]);
  m.disparar('pointerdown', { pointerType: 'pen', pointerId: 3, ...m.en(0, 0) });
  m.disparar('pointercancel', { pointerType: 'pen', pointerId: 3 });   // p. ej. el navegador lo toma para hacer zoom
  m.disparar('pointerup', { pointerType: 'pen', pointerId: 3, ...m.en(0, 0) });
  assert.equal(m.pulsadas.length, 2);
});

test('teclado: las flechas mueven el cursor, Intro juega y Escape cancela', () => {
  const m = montado();
  m.disparar('keydown', { key: 'Enter' });   // sin cursor todavía: nada
  assert.deepEqual(m.pulsadas, []);
  let movidas = 0;
  m.disparar('keydown', { key: 'ArrowDown', preventDefault: () => movidas++ });
  assert.equal(movidas, 1);
  assert.deepEqual(m.tablero.cursor, { x: 4, y: 4 });
  m.disparar('keydown', { key: 'ArrowRight' });
  m.disparar('keydown', { key: ' ' });
  assert.deepEqual(m.pulsadas, [[5, 4, COMO.TECLADO]]);
  m.disparar('keydown', { key: 'Escape' });
  assert.equal(m.tablero.cursor, null);
  assert.equal(m.canceladas(), 1);
  m.disparar('keydown', { key: 'ArrowUp' });
  m.disparar('blur');
  assert.equal(m.tablero.cursor, null);
});

test('antes de pintar no hay geometría: los toques no hacen nada', () => {
  const l = lienzo();
  const pulsadas = [];
  new Tablero(l.canvas, { alPulsar: (...a) => pulsadas.push(a), ventana: {} });
  l.disparar('pointerup', { pointerType: 'mouse', button: 0, clientX: 50, clientY: 60 });
  l.disparar('keydown', { key: 'ArrowUp' });
  assert.deepEqual(pulsadas, []);
});
