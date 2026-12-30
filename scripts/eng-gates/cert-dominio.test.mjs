import { test } from 'node:test';
import assert from 'node:assert/strict';
import { diasHasta, evaluar, rdapBaseParaTld, vencimientoDesdeRdap } from './cert-dominio.mjs';

test('elige el servidor RDAP del TLD desde el bootstrap de IANA', () => {
  const boot = { services: [[['com', 'net'], ['https://rdap.ejemplo/com/v1/']], [['lat'], ['http://x/', 'https://rdap.lat.ejemplo']]] };
  assert.equal(rdapBaseParaTld(boot, 'com'), 'https://rdap.ejemplo/com/v1/');
  assert.equal(rdapBaseParaTld(boot, 'LAT'), 'https://rdap.lat.ejemplo/');
  assert.equal(rdapBaseParaTld(boot, 'zz'), null);
});

const ahora = new Date('2026-12-25T00:00:00Z');

test('diasHasta cuenta días completos y tolera fechas inválidas', () => {
  assert.equal(diasHasta(new Date('2027-01-04T00:00:00Z'), ahora), 10);
  assert.equal(diasHasta(new Date('x'), ahora), null);
  assert.equal(diasHasta(null, ahora), null);
});

test('todo bien cuando faltan más días que los umbrales', () => {
  assert.deepEqual(evaluar({ certDias: 60, dominioDias: 200 }), { ok: true, urgente: false, problemas: [] });
});

test('certificado por vencer es urgente', () => {
  const v = evaluar({ certDias: 5, dominioDias: 200 });
  assert.equal(v.ok, false);
  assert.equal(v.urgente, true);
});

test('error de TLS es urgente aunque haya fecha', () => {
  assert.equal(evaluar({ certDias: 80, certError: 'CERT_HAS_EXPIRED', dominioDias: 200 }).urgente, true);
});

test('sin dato del dominio avisa pero no es urgente', () => {
  const v = evaluar({ certDias: 80, dominioDias: null });
  assert.equal(v.ok, false);
  assert.equal(v.urgente, false);
});

test('dominio por vencer es urgente', () => {
  assert.equal(evaluar({ certDias: 80, dominioDias: 30 }).urgente, true);
});

test('lee la fecha de expiración de RDAP', () => {
  const f = vencimientoDesdeRdap({ events: [{ eventAction: 'registration', eventDate: '2025-01-01T00:00:00Z' }, { eventAction: 'expiration', eventDate: '2027-03-01T00:00:00Z' }] });
  assert.equal(f.toISOString(), '2027-03-01T00:00:00.000Z');
  assert.equal(vencimientoDesdeRdap({}), null);
});
