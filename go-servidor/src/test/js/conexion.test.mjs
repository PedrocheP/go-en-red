// Tests de conexion.js con un WebSocket falso y un reloj falso que se adelanta a mano.
import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  ESPERA_APERTURA_MS, ESPERA_COMPROBACION_MS, ESPERA_RESPUESTA_MS, ESTADO, PLAZO_RECONEXION_MS, Conexion,
  direccionWebSocket,
} from '../../main/resources/web/conexion.js';
import { INTERVALO_PING_MS, TIEMPO_SIN_NOTICIAS_MS } from '../../main/resources/web/protocolo.js';

/** Un reloj falso: `avanzar(ms)` ejecuta lo que toque, en orden. */
class RelojFalso {
  #hora = 1_000_000;
  #tareas = [];
  #siguiente = 1;

  ahora = () => this.#hora;

  esperar = (ms, funcion) => this.#anadir(ms, funcion, false);

  repetir = (ms, funcion) => this.#anadir(ms, funcion, true);

  cancelar = (id) => {
    this.#tareas = this.#tareas.filter((t) => t.id !== id);
  };

  cancelarRepeticion = this.cancelar;

  #anadir(ms, funcion, repite) {
    const id = this.#siguiente++;
    this.#tareas.push({ id, cuando: this.#hora + ms, funcion, repite, cada: ms });
    return id;
  }

  /** Cuántas tareas hay pendientes. */
  get pendientes() {
    return this.#tareas.length;
  }

  avanzar(ms) {
    const fin = this.#hora + ms;
    for (;;) {
      const proxima = this.#tareas.filter((t) => t.cuando <= fin).sort((a, b) => a.cuando - b.cuando || a.id - b.id)[0];
      if (!proxima) {
        break;
      }
      this.#hora = Math.max(this.#hora, proxima.cuando);
      if (proxima.repite) {
        proxima.cuando += proxima.cada;
      } else {
        this.#tareas = this.#tareas.filter((t) => t !== proxima);
      }
      proxima.funcion();
    }
    this.#hora = fin;
  }

  /** Pasa el tiempo sin que se ejecute nada (el móvil dormido). */
  dormir(ms) {
    this.#hora += ms;
  }
}

/** Un WebSocket falso: lo que se envía queda en `enviados`; el servidor se simula con `abrir`, `llega` y `cortar`. */
class SocketFalso {
  readyState = 0;
  enviados = [];
  cerradoCon = undefined;
  onopen = null;
  onmessage = null;
  onclose = null;
  onerror = null;

  send(linea) {
    this.enviados.push(linea);
  }

  close(codigo) {
    this.readyState = 3;
    this.cerradoCon = codigo ?? null;
  }

  abrir() {
    this.readyState = 1;
    this.onopen?.({});
  }

  llega(linea) {
    this.onmessage?.({ data: linea });
  }

  cortar() {
    this.readyState = 3;
    this.onerror?.({});
    this.onclose?.({ code: 1006 });
  }
}

/** Una conexión con todo falso y el registro de lo que pasa. */
function crear(opciones = {}) {
  const reloj = new RelojFalso();
  const sockets = [];
  const recibidos = [];
  const estados = [];
  const conexion = new Conexion({
    url: 'ws://prueba/ws',
    alMensaje: (m) => recibidos.push(m.toLinea()),
    alEstado: (nuevo, anterior) => estados.push(`${anterior}>${nuevo}`),
    crearSocket: (url) => {
      assert.equal(url, 'ws://prueba/ws');
      const socket = new SocketFalso();
      sockets.push(socket);
      return socket;
    },
    reloj,
    esperaInicialMs: 500,
    ...opciones,
  });
  return { conexion, reloj, sockets, recibidos, estados, ultimo: () => sockets.at(-1) };
}

/** Entra con éxito: abre el socket, el servidor saluda y contesta LOGIN_OK. */
async function entrarBien(c, nombre = 'ana', contrasena = 'secreta') {
  const promesa = c.conexion.entrar(nombre, contrasena);
  c.ultimo().abrir();
  c.ultimo().llega('HELLO|2|RELOJ,RECONEXION');
  c.ultimo().llega(`LOGIN_OK|${nombre}`);
  await promesa;
}

test('direccionWebSocket: ws en http y wss en https, con el mismo host', () => {
  assert.equal(direccionWebSocket({ protocol: 'http:', host: 'localhost:8080' }), 'ws://localhost:8080/ws');
  assert.equal(direccionWebSocket({ protocol: 'https:', host: 'homelab.ts.net' }), 'wss://homelab.ts.net/ws');
});

test('entrar: envía HELLO y LOGIN al abrirse, y se cumple con LOGIN_OK', async () => {
  const c = crear();
  const promesa = c.conexion.entrar('ana', 'secreta');
  assert.equal(c.conexion.estado, ESTADO.CONECTANDO);
  assert.deepEqual(c.ultimo().enviados, []);
  c.ultimo().abrir();
  assert.deepEqual(c.ultimo().enviados, ['HELLO|2', 'LOGIN|ana|secreta']);
  c.ultimo().llega('HELLO|2|RELOJ');
  c.ultimo().llega('LOGIN_OK|ana');
  await promesa;
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
  assert.deepEqual(c.estados, ['INACTIVA>CONECTANDO', 'CONECTANDO>DENTRO']);
  assert.deepEqual(c.recibidos, [], 'ni el saludo ni LOGIN_OK son de la pantalla');
});

test('entrar: lo que llega justo detrás de LOGIN_OK ya se entrega, con el estado DENTRO', async () => {
  const c = crear();
  const promesa = c.conexion.entrar('ana', 'secreta');
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_OK|ana');
  c.ultimo().llega('INFO|Bienvenida');
  c.ultimo().llega('PLAYERS|ana,SALA');
  await promesa;
  assert.deepEqual(c.recibidos, ['INFO|Bienvenida', 'PLAYERS|ana,SALA']);
});

test('entrar: LOGIN_ERROR rechaza con el motivo y deja la conexión cerrada', async () => {
  const c = crear();
  const promesa = c.conexion.entrar('ana', 'mala');
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_ERROR|Contraseña incorrecta.');
  await assert.rejects(promesa, { message: 'Contraseña incorrecta.' });
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
  assert.equal(c.ultimo().cerradoCon !== undefined, true, 'el socket se cierra');
  assert.equal(c.reloj.pendientes, 0, 'sin temporizadores sueltos');
});

test('entrar: un ERROR (servidor lleno) rechaza con su texto, también con pipes dentro', async () => {
  const c = crear();
  const promesa = c.conexion.entrar('ana', 'x');
  c.ultimo().abrir();
  c.ultimo().llega('ERROR|El servidor está lleno | vuelve luego');
  await assert.rejects(promesa, { message: 'El servidor está lleno | vuelve luego' });
});

test('entrar: si el socket se cierra antes de entrar, rechaza', async () => {
  const c = crear();
  const promesa = c.conexion.entrar('ana', 'x');
  c.ultimo().cortar();
  await assert.rejects(promesa, /No se ha podido conectar/);
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
});

test('entrar: si no se abre en ESPERA_APERTURA_MS o no contesta al LOGIN en ESPERA_RESPUESTA_MS, rechaza', async () => {
  const a = crear();
  const sinAbrir = a.conexion.entrar('ana', 'x');
  a.reloj.avanzar(ESPERA_APERTURA_MS);
  await assert.rejects(sinAbrir, /no contesta/);

  const b = crear();
  const sinRespuesta = b.conexion.entrar('ana', 'x');
  b.ultimo().abrir();
  b.reloj.avanzar(ESPERA_RESPUESTA_MS - 1);
  assert.equal(b.conexion.estado, ESTADO.CONECTANDO);
  b.reloj.avanzar(1);
  await assert.rejects(sinRespuesta, /no ha contestado/);
});

test('entrar: si no se puede ni crear el socket (dirección mala), rechaza con el motivo', async () => {
  const c = crear({ crearSocket: () => { throw new Error('dirección no válida'); } });
  await assert.rejects(c.conexion.entrar('ana', 'x'), /dirección no válida/);
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
});

test('entrar: una conexión solo se usa una vez', async () => {
  const c = crear();
  await entrarBien(c);
  await assert.rejects(c.conexion.entrar('ana', 'x'), /ya se ha usado/);
});

test('enviar: solo con la sesión iniciada; escribe la línea del protocolo', async () => {
  const c = crear();
  assert.equal(c.conexion.enviar('STATS'), false);
  const promesa = c.conexion.entrar('ana', 'x');
  c.ultimo().abrir();
  assert.equal(c.conexion.enviar('STATS'), false, 'aún no ha llegado LOGIN_OK');
  c.ultimo().llega('LOGIN_OK|ana');
  await promesa;
  assert.equal(c.conexion.enviar('CHAT', 'hola | mundo'), true);
  assert.equal(c.conexion.enviar('MOVE', 3, 4), true);
  assert.deepEqual(c.ultimo().enviados.slice(2), ['CHAT|hola | mundo', 'MOVE|3|4']);
});

test('enviar: un mensaje mal formado lanza Error y no se envía', async () => {
  const c = crear();
  await entrarBien(c);
  const antes = c.ultimo().enviados.length;
  assert.throws(() => c.conexion.enviar('NO_EXISTE'), /Comando desconocido/);
  assert.throws(() => c.conexion.enviar('CHAT', 'a\nb'), /salto de línea/);
  assert.equal(c.ultimo().enviados.length, antes);
});

test('latido: PING cada INTERVALO_PING_MS; PONG no llega a la pantalla; líneas raras se ignoran', async () => {
  const c = crear();
  await entrarBien(c);
  c.reloj.avanzar(INTERVALO_PING_MS);
  assert.equal(c.ultimo().enviados.at(-1), 'PING');
  c.ultimo().llega('PONG');
  c.ultimo().llega('esto no es un comando');
  c.ultimo().llega('');
  c.reloj.avanzar(INTERVALO_PING_MS);
  assert.equal(c.ultimo().enviados.filter((l) => l === 'PING').length, 2);
  assert.deepEqual(c.recibidos, []);
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
});

test('latido: si en TIEMPO_SIN_NOTICIAS_MS no llega nada, se da por cortada y se reconecta', async () => {
  const c = crear();
  await entrarBien(c);
  c.reloj.avanzar(TIEMPO_SIN_NOTICIAS_MS);
  assert.equal(c.conexion.estado, ESTADO.DENTRO, 'justo en el límite todavía vale');
  c.reloj.avanzar(INTERVALO_PING_MS);
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
  assert.equal(c.sockets[0].cerradoCon !== undefined, true);
});

test('cualquier mensaje del servidor cuenta como noticia y aplaza el corte', async () => {
  const c = crear();
  await entrarBien(c);
  for (let i = 0; i < 6; i++) {
    c.reloj.avanzar(INTERVALO_PING_MS);
    c.ultimo().llega('PONG');
  }
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
});

test('corte: reconecta con esperas crecientes (500, 1000, 2000...) y vuelve a entrar con el mismo LOGIN', async () => {
  const c = crear();
  await entrarBien(c);
  c.recibidos.length = 0;
  c.estados.length = 0;
  c.ultimo().cortar();
  assert.deepEqual(c.estados, ['DENTRO>RECONECTANDO']);
  assert.equal(c.sockets.length, 1);

  c.reloj.avanzar(499);
  assert.equal(c.sockets.length, 1);
  c.reloj.avanzar(1);
  assert.equal(c.sockets.length, 2);
  c.ultimo().cortar();   // el primer intento ni se abre
  c.reloj.avanzar(999);
  assert.equal(c.sockets.length, 2);
  c.reloj.avanzar(1);
  assert.equal(c.sockets.length, 3);
  c.ultimo().abrir();
  assert.deepEqual(c.ultimo().enviados, ['HELLO|2', 'LOGIN|ana|secreta']);
  c.ultimo().llega('LOGIN_OK|ana');
  c.ultimo().llega('START|1|9|7.5|ana|luis|NEGRA|0|0|0|0');
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
  assert.deepEqual(c.estados, ['DENTRO>RECONECTANDO', 'RECONECTANDO>DENTRO']);
  assert.deepEqual(c.recibidos, ['START|1|9|7.5|ana|luis|NEGRA|0|0|0|0'], 'el START llega, el LOGIN_OK no');
  c.ultimo().llega('PLAYERS|ana,JUGANDO');
  assert.equal(c.recibidos.length, 2);
});

test('corte: si el servidor aún cree que seguimos conectados (LOGIN_ERROR), se reintenta', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  c.reloj.avanzar(500);
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_ERROR|ana ya está conectada.');
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
  c.reloj.avanzar(1000);
  assert.equal(c.sockets.length, 3);
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_OK|ana');
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
});

test('corte: la espera no pasa de 8 s', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  for (const espera of [500, 1000, 2000, 4000, 8000, 8000, 8000]) {
    c.reloj.avanzar(espera - 1);
    const antes = c.sockets.length;
    c.reloj.avanzar(1);
    assert.equal(c.sockets.length, antes + 1, `tras ${espera} ms`);
    c.ultimo().cortar();
  }
});

test('corte: pasado el plazo (servidor + 60 s) se rinde y queda PERDIDA', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  let intentos = 0;
  const parar = c.reloj.ahora() + PLAZO_RECONEXION_MS + 30_000;
  while (c.conexion.estado === ESTADO.RECONECTANDO && c.reloj.ahora() < parar) {
    c.reloj.avanzar(500);
    if (c.sockets.length > intentos + 1) {
      intentos = c.sockets.length - 1;
      c.ultimo().cortar();
    }
  }
  assert.equal(c.conexion.estado, ESTADO.PERDIDA);
  assert.ok(intentos > 5);
  const antes = c.sockets.length;
  c.reloj.avanzar(60_000);
  assert.equal(c.sockets.length, antes, 'ya no se intenta más');
  assert.equal(c.reloj.pendientes, 0);
});

test('corte: una conexión nueva que se corta nada más entrar vuelve a reconectar', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  c.reloj.avanzar(500);
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_OK|ana');
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
  c.ultimo().cortar();
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
  c.reloj.avanzar(500);
  assert.equal(c.sockets.length, 3);
});

test('un socket viejo que habla o se cierra después de soltarlo no molesta', async () => {
  const c = crear();
  await entrarBien(c);
  const viejo = c.ultimo();
  viejo.cortar();
  c.reloj.avanzar(500);
  c.ultimo().abrir();
  c.ultimo().llega('LOGIN_OK|ana');
  c.recibidos.length = 0;
  viejo.llega('CHAT|fantasma|hola');
  viejo.onclose?.({ code: 1006 });
  assert.deepEqual(c.recibidos, []);
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
});

test('cerrar: envía BYE, cierra con 1000, no reconecta y deja los temporizadores limpios', async () => {
  const c = crear();
  await entrarBien(c);
  c.conexion.cerrar();
  assert.equal(c.ultimo().enviados.at(-1), 'BYE');
  assert.equal(c.ultimo().cerradoCon, 1000);
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
  assert.equal(c.reloj.pendientes, 0);
  c.ultimo().onclose?.({ code: 1000 });
  c.reloj.avanzar(120_000);
  assert.equal(c.sockets.length, 1);
  assert.equal(c.conexion.enviar('STATS'), false);
  c.conexion.cerrar();   // una segunda vez no hace nada
  assert.equal(c.ultimo().enviados.filter((l) => l === 'BYE').length, 1);
});

test('cerrar mientras se entra por primera vez: entrar() se rechaza en vez de quedarse esperando', async () => {
  for (const abierto of [false, true]) {
    const c = crear();
    const promesa = c.conexion.entrar('ana', 'x');
    if (abierto) {
      c.ultimo().abrir();
    }
    c.conexion.cerrar();
    await assert.rejects(promesa, { message: 'Se ha cancelado la entrada.' });
    assert.equal(c.conexion.estado, ESTADO.CERRADA);
    assert.equal(c.reloj.pendientes, 0);
    assert.notEqual(c.ultimo().cerradoCon, undefined, 'el socket se cierra');
    c.ultimo().llega('LOGIN_OK|ana');   // si llega tarde, no cambia nada
    assert.equal(c.conexion.estado, ESTADO.CERRADA);
  }
});

test('cerrar durante la reconexión: deja de intentarlo', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  c.conexion.cerrar();
  c.reloj.avanzar(120_000);
  assert.equal(c.sockets.length, 1);
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
  assert.equal(c.reloj.pendientes, 0);
});

test('cerrar a mitad de un intento de reconexión: el LOGIN_OK que llegue tarde no resucita nada', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().cortar();
  c.reloj.avanzar(500);
  const intento = c.ultimo();
  intento.abrir();
  c.conexion.cerrar();
  intento.llega('LOGIN_OK|ana');
  assert.equal(c.conexion.estado, ESTADO.CERRADA);
  assert.equal(c.reloj.pendientes, 0);
});

test('comprobar: con el socket ya cerrado, reconecta en el acto', async () => {
  const c = crear();
  await entrarBien(c);
  c.ultimo().readyState = 3;   // el navegador lo cerró sin avisar (móvil dormido)
  c.conexion.comprobar();
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
  c.reloj.avanzar(500);
  assert.equal(c.sockets.length, 2);
});

test('comprobar: con el socket abierto envía PING y, si no hay respuesta, reconecta', async () => {
  const c = crear();
  await entrarBien(c);
  c.conexion.comprobar();
  assert.equal(c.ultimo().enviados.at(-1), 'PING');
  c.reloj.avanzar(ESPERA_COMPROBACION_MS - 1);
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
  c.reloj.avanzar(1);
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
});

test('comprobar: si el servidor contesta a tiempo, no pasa nada', async () => {
  const c = crear();
  await entrarBien(c);
  c.conexion.comprobar();
  c.conexion.comprobar();   // dos seguidas no apilan vigilantes
  c.ultimo().llega('PONG');
  c.reloj.avanzar(ESPERA_COMPROBACION_MS * 2);
  assert.equal(c.conexion.estado, ESTADO.DENTRO);
});

test('comprobar: tras dormir el móvil (la hora salta, los temporizadores no corrieron) se detecta al despertar', async () => {
  const c = crear();
  await entrarBien(c);
  c.reloj.dormir(10 * 60_000);
  c.reloj.avanzar(INTERVALO_PING_MS);   // el primer latido al despertar ve que lleva 10 min sin noticias
  assert.equal(c.conexion.estado, ESTADO.RECONECTANDO);
});

test('comprobar: no hace nada antes de entrar, después de cerrar ni mientras se reconecta', async () => {
  const c = crear();
  c.conexion.comprobar();
  await entrarBien(c);
  c.ultimo().cortar();
  c.conexion.comprobar();
  assert.equal(c.sockets.length, 1);
  c.conexion.cerrar();
  c.conexion.comprobar();
  assert.equal(c.sockets.length, 1);
});
