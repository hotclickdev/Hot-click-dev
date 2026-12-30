import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  evaluateAmenazas,
  evaluateDatosAcceso,
  evaluatePentest,
  evaluateSeguridadMerge,
  evaluateStripeTests,
  isDocOConfig,
  isIpv4Publica,
  pathDeCabecera,
  scanDatosAccesoDetalle,
  isSuperficieSeguridad,
  scanDatosAcceso,
  scanCopilotTenantArgs,
} from './seguridad-merge.mjs';

const COPILOT = 'Hot_click_outlet/src/main/java/com/hotclick/service/copilot/AiCopilotToolDefinitions.java';
const STRIPE = 'Hot_click_outlet/src/main/java/com/hotclick/service/stripe/StripeWebhookSupport.java';
const PENDIENTE = 'estado: pendiente\nfecha:\nalcance: login, tenant, stripe, copilot\naltos-abiertos:\n';

test('superficie reconoce copilot, stripe y security', () => {
  assert.equal(isSuperficieSeguridad(COPILOT), true);
  assert.equal(isSuperficieSeguridad(STRIPE), true);
  assert.equal(isSuperficieSeguridad('Hot_click_outlet/src/main/java/com/hotclick/security/CompanyScope.java'), true);
  assert.equal(isSuperficieSeguridad('Hot_click_outlet/src/main/java/com/hotclick/service/PedidoService.java'), false);
});

test('amenazas falla si copilot cambia sin el markdown', () => {
  const verdict = evaluateAmenazas([COPILOT]);
  assert.equal(verdict.ok, false);
});

test('amenazas pasa si el markdown va en el mismo diff', () => {
  const verdict = evaluateAmenazas([COPILOT, 'docs/security/amenazas-activas.md']);
  assert.equal(verdict.ok, true);
});

test('stripe sin test nominal falla', () => {
  const verdict = evaluateStripeTests({ changedFiles: [STRIPE], testFiles: ['FooTest.java'] });
  assert.equal(verdict.ok, false);
});

test('stripe con test nominal pasa', () => {
  const verdict = evaluateStripeTests({
    changedFiles: [STRIPE],
    testFiles: ['Hot_click_outlet/src/test/java/com/hotclick/service/stripe/StripeWebhookSupportTest.java'],
  });
  assert.equal(verdict.ok, true);
});

test('tool con empresaId en el JSON falla', () => {
  const verdict = scanCopilotTenantArgs([
    { path: COPILOT, text: 'Map.of("empresaId", Map.of("type", "string"))' },
  ]);
  assert.equal(verdict.ok, false);
});

test('log con empresaId= no es argumento', () => {
  const verdict = scanCopilotTenantArgs([
    { path: COPILOT, text: 'log.warn("[AI] empresaId={} ", empresaId);' },
  ]);
  assert.equal(verdict.ok, true);
});

test('pentest pendiente no bloquea', () => {
  assert.equal(evaluatePentest(PENDIENTE).ok, true);
});

test('vigente incompleto falla', () => {
  const text = 'estado: vigente\nfecha: 2026-10-01\nalcance: login\naltos-abiertos: 2\n';
  assert.equal(evaluatePentest(text, new Date('2026-10-06T00:00:00Z')).ok, false);
});

test('vigente completo pasa', () => {
  const text = 'estado: vigente\nfecha: 2026-10-01\nalcance: login, tenant, stripe, copilot\naltos-abiertos: 0\n';
  assert.equal(evaluatePentest(text, new Date('2026-10-06T00:00:00Z')).ok, true);
});

test('pasada vieja deja de ser vigente', () => {
  const text = 'estado: vigente\nfecha: 2025-01-01\nalcance: login, tenant, stripe, copilot\naltos-abiertos: 0\n';
  assert.equal(evaluatePentest(text, new Date('2026-10-06T00:00:00Z')).ok, false);
});

test('evaluate combina y el label salta el gate', () => {
  const fail = evaluateSeguridadMerge({
    changedFiles: [COPILOT],
    testFiles: [],
    pentestText: PENDIENTE,
    copilotFiles: [],
    skip: false,
  });
  assert.equal(fail.ok, false);
  const skipped = evaluateSeguridadMerge({
    changedFiles: [COPILOT],
    testFiles: [],
    pentestText: 'estado: roto',
    copilotFiles: [{ path: COPILOT, text: '"empresaId"' }],
    skip: true,
  });
  assert.equal(skipped.ok, true);
});

// ── Datos de acceso (repo público) ──────────────────────────────────────────
// IP pública inventada, armada por partes para que el propio archivo no la
// contenga literal (los .test. igual quedan fuera del escaneo).
const PUB = ['18', '200', '10', '5'].join('.');

function diff(path, lines) {
  return [`diff --git a/${path} b/${path}`, `--- a/${path}`, `+++ b/${path}`, `@@ -0,0 +1,${lines.length} @@`, ...lines.map((l) => `+${l}`)].join('\n');
}

test('datos de acceso: IP pública en un md nuevo falla sin reimprimir el valor', () => {
  const verdict = evaluateDatosAcceso(diff('docs/infra/nota.md', ['hola', `servidor en ${PUB}`]));
  assert.equal(verdict.ok, false);
  assert.match(verdict.reason, /docs\/infra\/nota\.md:2 \(IP pública\)/);
  assert.equal(verdict.reason.includes(PUB), false);
});

test('datos de acceso: llave SSH y ssh -i con ruta real fallan; marcador pasa', () => {
  assert.equal(scanDatosAcceso(diff('README.md', ['ssh -i "mi-llave.pem" usuario@host'])).length, 1);
  assert.equal(scanDatosAcceso(diff('README.md', ['ssh -i ~/.ssh/prod usuario@host']))[0].tipo, 'llave SSH');
  assert.equal(scanDatosAcceso(diff('README.md', ['ssh -i "<LLAVE_SSH>" <USUARIO_SSH>@<IP_SERVIDOR>'])).length, 0);
  assert.equal(scanDatosAcceso(diff('docs/qa/x.md', ['mkcert -key-file localhost-key.pem localhost'])).length, 0);
});

test('datos de acceso: privadas, documentación, resolvers, código y pruebas no cuentan', () => {
  const ok = [
    'http://127.0.0.1:8080 y 192.168.1.20 y 10.0.0.1 y 172.20.0.5',
    'ejemplo 203.0.113.10 y 198.51.100.7 y 192.0.2.1',
    'dns 8.8.8.8 y 1.1.1.1',
    `permitido ${PUB} datos-acceso-ok`,
  ];
  assert.equal(scanDatosAcceso(diff('docs/a.md', ok)).length, 0);
  assert.equal(scanDatosAcceso(diff('Hot_click_outlet/src/test/java/X.java', [PUB])).length, 0);
  assert.equal(scanDatosAcceso(diff('Hot_click_outlet/frontend/src/a.test.ts', [PUB])).length, 0);
  assert.equal(scanDatosAcceso(diff('Hot_click_outlet/src/main/java/Y.java', [PUB])).length, 0);
});

test('datos de acceso: cuenta la línea correcta y respeta el skip del gate', () => {
  const d = ['--- a/x.yml', '+++ b/x.yml', '@@ -10,2 +40,3 @@', ' contexto', '-viejo', '+nuevo', `+host: ${PUB}`].join('\n');
  assert.deepEqual(scanDatosAcceso(d), [{ path: 'x.yml', line: 42, tipo: 'IP pública' }]);
  assert.equal(isIpv4Publica(['300', '1', '1', '1']), false);
  const base = { changedFiles: [], testFiles: [], pentestText: PENDIENTE, copilotFiles: [] };
  assert.equal(evaluateSeguridadMerge({ ...base, skip: false, diffText: d }).ok, false);
  assert.equal(evaluateSeguridadMerge({ ...base, skip: true, diffText: d }).ok, true);
  assert.equal(evaluateSeguridadMerge({ ...base, skip: false }).ok, true);
});

test('datos de acceso M1: IP al final de una frase con punto se detecta; versiones de 5 partes no', () => {
  assert.equal(scanDatosAcceso(diff('docs/a.md', [`el servidor está en ${PUB}.`])).length, 1);
  assert.equal(scanDatosAcceso(diff('docs/a.md', [`(${PUB}), luego`])).length, 1);
  assert.equal(scanDatosAcceso(diff('docs/a.md', [`version ${PUB}.7`])).length, 0);
});

test('datos de acceso B1: cabecera entre comillas (nombre con tilde) también se escanea', () => {
  const d = ['--- "a/docs/migraci\\303\\263n.md"', '+++ "b/docs/migración.md"', '@@ -0,0 +1 @@', `+host ${PUB}`].join('\n');
  assert.deepEqual(scanDatosAcceso(d), [{ path: 'docs/migración.md', line: 1, tipo: 'IP pública' }]);
  assert.equal(pathDeCabecera('+++ /dev/null'), null);
});

test('datos de acceso B2: scripts, xml, html y nginx entran al alcance; código Java y pruebas no', () => {
  for (const f of ['loadtest/k6.js', 'deploy/subir.mjs', 'scripts/a.ts', 'pom.xml', 'docs/x.html', 'deploy/nginx/sites-available/hotclick', 'nginx.conf']) {
    assert.equal(isDocOConfig(f), true, f);
  }
  for (const f of ['Hot_click_outlet/src/main/java/A.java', 'Hot_click_outlet/frontend/src/a.ts', 'scripts/eng-gates/x.test.mjs']) {
    assert.equal(isDocOConfig(f), false, f);
  }
  assert.equal(scanDatosAcceso(diff('docs/tls.md', ['ssl_certificate /etc/letsencrypt/live/x/fullchain.pem; privkey.pem'])).length, 0);
});

test('datos de acceso B3: el marcador de omisión queda registrado sin el valor', () => {
  const { hits, omitidas } = scanDatosAccesoDetalle(diff('docs/a.md', ['hola', `ok ${PUB} datos-acceso-ok`]));
  assert.equal(hits.length, 0);
  assert.deepEqual(omitidas, [{ path: 'docs/a.md', line: 2 }]);
  const v = evaluateDatosAcceso(diff('docs/a.md', [`ok ${PUB} datos-acceso-ok`]));
  assert.equal(v.ok, true);
  assert.match(v.reason, /1 línea\(s\) con datos-acceso-ok: docs\/a\.md:1/);
  assert.equal(v.reason.includes(PUB), false);
});
