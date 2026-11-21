// Tests de reloj.js: casos a mano y el cruce con el Reloj de Java (relojes-cruce.json).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

import * as T from '../../main/resources/web/reloj.js';

const { Reloj } = T;
const cruce = JSON.parse(readFileSync(new URL('./relojes-cruce.json', import.meta.url), 'utf8'));

/** Un reloj con una hora falsa que se adelanta a mano. */
function conHoraFalsa(control) {
  const hora = { ahora: 5000 };
  const reloj = new Reloj(control, () => hora.ahora);
  return { reloj, avanzar: (ms) => { hora.ahora += ms; } };
}

test('cruce con Java: cada escenario de relojes-cruce.json marca lo mismo que Reloj de Java', () => {
  assert.ok(cruce.escenarios.length >= 20);
  let pasos = 0;
  cruce.escenarios.forEach((escenario, n) => {
    const control = T.controlTiempo(escenario.principalS, escenario.byoyomiS, escenario.periodos);
    const { reloj, avanzar } = conHoraFalsa(control);
    escenario.pasos.forEach((paso, i) => {
      const contexto = `escenario ${n + 1} (${T.textoControl(control)}, ${escenario.sincronizado ? 'con avisos' : 'solo'}),`
        + ` paso ${i + 1} ${JSON.stringify(paso.hace)}`;
      const { op } = paso.hace;
      if (op === 'arrancar') {
        reloj.arrancar(paso.hace.color);
      } else if (op === 'avanzar') {
        avanzar(paso.hace.ms);
      } else if (op === 'pulsar') {
        assert.equal(reloj.pulsar(), paso.hace.aTiempo, `${contexto}: pulsar`);
      } else if (op === 'parar') {
        reloj.parar();
      } else if (op === 'sincronizar') {
        reloj.sincronizar(paso.hace.enMarcha, paso.hace.negras, paso.hace.blancas);
      } else {
        assert.fail(`${contexto}: operación desconocida`);
      }
      const marca = paso.marca;
      assert.equal(reloj.enMarcha, marca.enMarcha, `${contexto}: en marcha`);
      assert.equal(reloj.msHastaCaer(), marca.msHastaCaer, `${contexto}: ms hasta caer`);
      for (const color of ['NEGRA', 'BLANCA']) {
        const [restante, principal, periodos, caido, byoyomi] = marca[color];
        assert.equal(reloj.restanteMs(color), restante, `${contexto}: ${color} restante`);
        assert.equal(reloj.principalMs(color), principal, `${contexto}: ${color} principal`);
        assert.equal(reloj.periodos(color), periodos, `${contexto}: ${color} periodos`);
        assert.equal(reloj.haCaido(color), caido === 1, `${contexto}: ${color} caído`);
        assert.equal(reloj.estaEnByoyomi(color), byoyomi === 1, `${contexto}: ${color} byo-yomi`);
      }
      pasos++;
    });
  });
  assert.ok(pasos > 500, `solo se han comparado ${pasos} pasos`);
});

test('el cruce con Java cubre los relojes parados, los que caen y los que entran en byo-yomi', () => {
  const marcas = cruce.escenarios.flatMap((e) => e.pasos.map((p) => p.marca));
  assert.ok(marcas.some((m) => m.enMarcha === 'VACIA'));
  assert.ok(marcas.some((m) => m.NEGRA[3] === 1 || m.BLANCA[3] === 1), 'nadie ha perdido por tiempo');
  assert.ok(marcas.some((m) => m.NEGRA[4] === 1 || m.BLANCA[4] === 1), 'nadie ha entrado en byo-yomi');
  assert.ok(marcas.some((m) => m.msHastaCaer === -1));
  assert.ok(marcas.some((m) => m.msHastaCaer > 0));
});

test('controlTiempo valida lo que se le da y no se puede cambiar', () => {
  assert.deepEqual({ ...T.controlTiempo(600, 30, 3) }, { principalS: 600, byoyomiS: 30, periodos: 3 });
  assert.equal(Object.isFrozen(T.controlTiempo(0, 0, 0)), true);
  assert.throws(() => T.controlTiempo(-1, 0, 0), /enteros no negativos/);
  assert.throws(() => T.controlTiempo(1.5, 0, 0), /enteros no negativos/);
  assert.throws(() => T.controlTiempo('3', 0, 0), /enteros no negativos/);
  assert.throws(() => T.controlTiempo(60, 30, 0), /byo-yomi/);
  assert.throws(() => T.controlTiempo(60, 0, 3), /byo-yomi/);
  assert.equal(T.tieneLimite(T.SIN_LIMITE), false);
  assert.equal(T.tieneLimite(T.controlTiempo(0, 10, 2)), true);
  assert.equal(T.tieneLimite(T.controlTiempo(60, 0, 0)), true);
});

test('textoControl escribe el tiempo como el escritorio (ControlTiempo.toString)', () => {
  assert.equal(T.textoControl(T.controlTiempo(600, 30, 3)), '10 min + 3x30 s');
  assert.equal(T.textoControl(T.controlTiempo(300, 0, 0)), '5 min');
  assert.equal(T.textoControl(T.controlTiempo(0, 20, 5)), '5x20 s');
  assert.equal(T.textoControl(T.controlTiempo(90, 0, 0)), '90 s');
  assert.equal(T.textoControl(T.controlTiempo(90, 10, 2)), '90 s + 2x10 s');
  assert.equal(T.textoControl(T.SIN_LIMITE), 'Sin límite');
});

test('textoReloj redondea los segundos hacia arriba y pone las horas', () => {
  assert.equal(T.textoReloj(0), '0:00');
  assert.equal(T.textoReloj(-5), '0:00');
  assert.equal(T.textoReloj(1), '0:01');
  assert.equal(T.textoReloj(999), '0:01');
  assert.equal(T.textoReloj(1000), '0:01');
  assert.equal(T.textoReloj(1001), '0:02');
  assert.equal(T.textoReloj(545000), '9:05');
  assert.equal(T.textoReloj(3599000), '59:59');
  assert.equal(T.textoReloj(3600000), '1:00:00');
  assert.equal(T.textoReloj(3750000), '1:02:30');
});

test('sin límite el reloj no cuenta nada ni hace perder a nadie', () => {
  const { reloj, avanzar } = conHoraFalsa(T.SIN_LIMITE);
  reloj.arrancar('NEGRA');
  avanzar(10 * 3600 * 1000);
  assert.equal(reloj.haCaido('NEGRA'), false);
  assert.equal(reloj.restanteMs('NEGRA'), 0);
  assert.equal(reloj.msHastaCaer(), -1);
  assert.equal(reloj.estaEnByoyomi('NEGRA'), false);
  assert.equal(reloj.pulsar(), true);
});

test('el tiempo principal solo corre para quien tiene el turno y pulsar pasa el turno', () => {
  const { reloj, avanzar } = conHoraFalsa(T.controlTiempo(60, 0, 0));
  assert.equal(reloj.enMarcha, 'VACIA');
  assert.equal(reloj.msHastaCaer(), -1);
  assert.equal(reloj.restanteMs('NEGRA'), 60000);
  avanzar(5000);
  assert.equal(reloj.restanteMs('NEGRA'), 60000, 'parado: no corre');

  reloj.arrancar('NEGRA');
  avanzar(10000);
  assert.equal(reloj.restanteMs('NEGRA'), 50000);
  assert.equal(reloj.restanteMs('BLANCA'), 60000);
  assert.equal(reloj.msHastaCaer(), 50000);
  assert.equal(reloj.pulsar(), true);
  assert.equal(reloj.enMarcha, 'BLANCA');
  avanzar(20000);
  assert.equal(reloj.restanteMs('NEGRA'), 50000);
  assert.equal(reloj.restanteMs('BLANCA'), 40000);
  reloj.parar();
  avanzar(99000);
  assert.equal(reloj.restanteMs('BLANCA'), 40000);
  assert.throws(() => reloj.pulsar(), /parado/);
  assert.throws(() => reloj.arrancar('VACIA'), /negras o de blancas/);
});

test('sin tiempo principal ni byo-yomi a tiempo: se pierde por tiempo y pulsar lo dice', () => {
  const { reloj, avanzar } = conHoraFalsa(T.controlTiempo(10, 0, 0));
  reloj.arrancar('NEGRA');
  avanzar(10000);
  assert.equal(reloj.haCaido('NEGRA'), true);
  assert.equal(reloj.msHastaCaer(), 0);
  assert.equal(reloj.restanteMs('NEGRA'), 0);
  assert.equal(reloj.pulsar(), false);
  assert.equal(reloj.enMarcha, 'VACIA');
  assert.equal(reloj.haCaido('NEGRA'), true);
});

test('byo-yomi: jugar a tiempo conserva el periodo entero; dejarlo pasar gasta uno', () => {
  const { reloj, avanzar } = conHoraFalsa(T.controlTiempo(10, 30, 3));
  reloj.arrancar('NEGRA');
  avanzar(10000);
  assert.equal(reloj.estaEnByoyomi('NEGRA'), true);
  assert.equal(reloj.periodos('NEGRA'), 3);
  assert.equal(reloj.restanteMs('NEGRA'), 30000);
  assert.equal(reloj.msHastaCaer(), 90000);
  avanzar(12000);
  assert.equal(reloj.restanteMs('NEGRA'), 18000);
  assert.equal(reloj.pulsar(), true);   // a tiempo: no gasta ningún periodo
  reloj.pulsar();                        // las blancas juegan en el acto
  assert.equal(reloj.periodos('NEGRA'), 3);
  assert.equal(reloj.restanteMs('NEGRA'), 30000);

  avanzar(35000);                        // se pasa un periodo (30 s) y gasta 5 s del siguiente
  assert.equal(reloj.periodos('NEGRA'), 2);
  assert.equal(reloj.restanteMs('NEGRA'), 25000);
  assert.equal(reloj.msHastaCaer(), 25000 + 30000);
  avanzar(55000);
  assert.equal(reloj.haCaido('NEGRA'), true);
  assert.equal(reloj.estaEnByoyomi('NEGRA'), false);
});

test('sincronizar pone el reloj como el CLOCK del servidor y sigue contando solo', () => {
  const { reloj, avanzar } = conHoraFalsa(T.controlTiempo(600, 30, 3));
  reloj.sincronizar('BLANCA', [598000, 3, 598000], [412000, 3, 412000]);
  assert.equal(reloj.enMarcha, 'BLANCA');
  assert.equal(reloj.restanteMs('NEGRA'), 598000);
  assert.equal(reloj.restanteMs('BLANCA'), 412000);
  avanzar(2500);
  assert.equal(reloj.restanteMs('BLANCA'), 409500);
  assert.equal(reloj.restanteMs('NEGRA'), 598000);
  reloj.sincronizar('VACIA', [598000, 3, 598000], [409000, 3, 409000]);
  avanzar(60000);
  assert.equal(reloj.restanteMs('BLANCA'), 409000, 'parado en el recuento');
});

test('sincronizar en byo-yomi tiene en cuenta lo que ya lleva gastado del periodo', () => {
  const { reloj, avanzar } = conHoraFalsa(T.controlTiempo(600, 30, 3));
  reloj.sincronizar('NEGRA', [0, 2, 12000], [300000, 3, 300000]);
  assert.equal(reloj.estaEnByoyomi('NEGRA'), true);
  assert.equal(reloj.restanteMs('NEGRA'), 12000);
  avanzar(5000);
  assert.equal(reloj.restanteMs('NEGRA'), 7000);
  assert.equal(reloj.periodos('NEGRA'), 2);
  avanzar(7000);                          // se acaba el periodo: pasa al siguiente
  assert.equal(reloj.periodos('NEGRA'), 1);
  assert.equal(reloj.restanteMs('NEGRA'), 30000);
});

test('sincronizar con un reloj ya caído (sin tiempo ni periodos) lo da por perdido', () => {
  const { reloj } = conHoraFalsa(T.controlTiempo(60, 30, 1));
  reloj.sincronizar('VACIA', [0, 0, 0], [20000, 1, 20000]);
  assert.equal(reloj.haCaido('NEGRA'), true);
  assert.equal(reloj.haCaido('BLANCA'), false);
  assert.equal(reloj.restanteMs('NEGRA'), 0);
  // Los valores negativos se tratan como 0
  reloj.sincronizar('VACIA', [-5, -1, -9], [20000, 1, 20000]);
  assert.equal(reloj.haCaido('NEGRA'), true);
});

test('por defecto usa la hora del navegador (performance.now)', () => {
  const reloj = new Reloj(T.controlTiempo(60, 0, 0));
  reloj.arrancar('NEGRA');
  assert.ok(reloj.restanteMs('NEGRA') <= 60000 && reloj.restanteMs('NEGRA') > 59000);
  assert.equal(reloj.control.principalS, 60);
});
