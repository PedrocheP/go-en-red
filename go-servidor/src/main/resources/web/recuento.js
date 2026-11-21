// Recuento por área (reglas chinas): copia en JavaScript de common/model/ScoreCalculator.java.
// Cada jugador suma sus piedras vivas más las intersecciones vacías rodeadas solo por las suyas; las
// blancas suman además el komi. Sirve para enseñar el territorio y la puntuación provisional mientras se
// marcan las piedras muertas: el resultado de verdad lo manda el servidor en GAME_OVER.
// recuentos-cruce.json (generado por Java con ScoreCalculator) comprueba que las dos copias coinciden.
// Sin DOM: lo usa el navegador y, en los tests, Node.

import { COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA } from './protocolo.js';

// Metodos
/** @returns {string} la clave de una casilla para los Set y Map: "x,y" */
export function clave(x, y) {
  return `${x},${y}`;
}

/**
 * El tablero sin las piedras muertas, como lista fila a fila (índice y*tamano + x) de colores.
 * Las casillas marcadas que caen fuera se ignoran.
 */
function sinMuertas(tablero, muertas) {
  const n = tablero.tamano;
  const celdas = new Array(n * n);
  for (let y = 0; y < n; y++) {
    for (let x = 0; x < n; x++) {
      celdas[y * n + x] = tablero.get(x, y);
    }
  }
  for (const { x, y } of muertas) {
    if (Number.isInteger(x) && Number.isInteger(y) && x >= 0 && x < n && y >= 0 && y < n) {
      celdas[y * n + x] = COLOR_VACIA;
    }
  }
  return celdas;
}

/** Las regiones vacías rodeadas por un solo color: índice de casilla → dueño. */
function territorioDe(celdas, n) {
  const duenos = new Map();
  const visitado = new Uint8Array(n * n);
  for (let inicio = 0; inicio < n * n; inicio++) {
    if (celdas[inicio] !== COLOR_VACIA || visitado[inicio]) {
      continue;
    }
    // Casilla vacía nueva: se recorre toda su región y se apunta qué colores la tocan
    const bordes = new Set();
    const region = [];
    const pendientes = [inicio];
    visitado[inicio] = 1;
    while (pendientes.length > 0) {
      const actual = pendientes.pop();
      region.push(actual);
      const x = actual % n;
      const vecinos = [];
      if (x > 0) {
        vecinos.push(actual - 1);
      }
      if (x < n - 1) {
        vecinos.push(actual + 1);
      }
      if (actual >= n) {
        vecinos.push(actual - n);
      }
      if (actual < n * (n - 1)) {
        vecinos.push(actual + n);
      }
      for (const v of vecinos) {
        if (celdas[v] === COLOR_VACIA) {
          if (!visitado[v]) {
            visitado[v] = 1;
            pendientes.push(v);
          }
        } else {
          bordes.add(celdas[v]);
        }
      }
    }
    if (bordes.size === 1) {
      const [dueno] = bordes;
      for (const casilla of region) {
        duenos.set(casilla, dueno);
      }
    }
  }
  return duenos;
}

/**
 * Dueño de cada casilla de territorio (las neutrales, que tocan a los dos colores, no salen).
 *
 * @param {{tamano: number, get: function(number, number): string}} tablero una Partida de reglas.js, por ejemplo
 * @param {{x: number, y: number}[]} muertas las piedras marcadas como muertas: su sitio puede ser territorio
 * @returns {{x: number, y: number, dueno: string}[]} fila a fila, de arriba abajo
 */
export function territorio(tablero, muertas = []) {
  const n = tablero.tamano;
  const duenos = territorioDe(sinMuertas(tablero, muertas), n);
  return [...duenos.entries()].sort((a, b) => a[0] - b[0])
    .map(([indice, dueno]) => ({ x: indice % n, y: Math.floor(indice / n), dueno }));
}

/**
 * La puntuación por área.
 *
 * @param {{tamano: number, get: function(number, number): string}} tablero
 * @param {{x: number, y: number}[]} muertas
 * @param {number} komi puntos para las blancas
 * @returns {{negras: number, blancas: number}} las de las blancas ya llevan el komi
 */
export function puntuacion(tablero, muertas, komi) {
  const n = tablero.tamano;
  const celdas = sinMuertas(tablero, muertas);
  let negras = 0;
  let blancas = 0;
  for (const color of [...celdas, ...territorioDe(celdas, n).values()]) {
    if (color === COLOR_NEGRA) {
      negras++;
    } else if (color === COLOR_BLANCA) {
      blancas++;
    }
  }
  return { negras, blancas: blancas + komi };
}
