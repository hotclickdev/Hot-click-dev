import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { blockingHighAlerts, parseRules, runGate } from './zap-high-gate.mjs';

const RULES_PATH = fileURLToPath(new URL('../../.zap/rules.tsv', import.meta.url));

const report = (alerts) => ({ site: [{ '@name': 'http://127.0.0.1:8080', alerts }] });

test('el rules.tsv versionado es válido', () => {
  const rules = parseRules(readFileSync(RULES_PATH, 'utf8'));
  assert.ok(rules.size > 0);
  assert.equal(rules.get('10038')?.action, 'FAIL');
});

test('parseRules rechaza acciones inválidas e IGNORE sin motivo', () => {
  assert.throws(() => parseRules('10038\tBLOCK\tx'));
  assert.throws(() => parseRules('10038\tIGNORE'));
  assert.throws(() => parseRules('abc\tWARN\tx'));
  assert.equal(parseRules('# comentario\n\n10038\tWARN\n').get('10038').action, 'WARN');
});

test('una alerta alta nueva bloquea', () => {
  const r = report([{ pluginid: '40012', riskcode: '3', confidence: '2', name: 'XSS', count: '1' }]);
  const b = blockingHighAlerts(r, new Map());
  assert.equal(b.length, 1);
  assert.equal(b[0].pluginid, '40012');
});

test('media/baja/informativa no bloquean', () => {
  const r = report([
    { pluginid: '10055', riskcode: '2', confidence: '3' },
    { pluginid: '90004', riskcode: '1', confidence: '2' },
    { pluginid: '10027', riskcode: '0', confidence: '2' },
  ]);
  assert.equal(blockingHighAlerts(r, new Map()).length, 0);
});

test('IGNORE con motivo y falsos positivos (confidence 0) no bloquean; WARN sí', () => {
  const r = report([
    { pluginid: '1', riskcode: '3', confidence: '2' },
    { pluginid: '2', riskcode: '3', confidence: '0' },
    { pluginid: '3', riskcode: '3', confidence: '1' },
  ]);
  const rules = parseRules('1\tIGNORE\tfalso positivo documentado\n3\tWARN\tx\n');
  assert.deepEqual(blockingHighAlerts(r, rules).map((b) => b.pluginid), ['3']);
});

test('OUTOFSCOPE no exceptúa una alta', () => {
  const r = report([{ pluginid: '4', riskcode: '3', confidence: '2' }]);
  const rules = parseRules('4\tOUTOFSCOPE\thttp://127.0.0.1:8080/prueba.*\n');
  assert.deepEqual(blockingHighAlerts(r, rules).map((b) => b.pluginid), ['4']);
});

test('runGate falla sin sitios escaneados o con altas, y pasa sin altas', () => {
  const dir = mkdtempSync(join(tmpdir(), 'zap-gate-'));
  const path = join(dir, 'reporte.json');
  const gate = (contenido) => {
    writeFileSync(path, JSON.stringify(contenido));
    return runGate(path, RULES_PATH);
  };
  try {
    assert.equal(gate({}), 1);
    assert.equal(gate({ site: [] }), 1);
    assert.equal(gate(report([{ pluginid: '40012', riskcode: '3', confidence: '2' }])), 1);
    assert.equal(gate(report([])), 0);
  } finally {
    rmSync(dir, { recursive: true });
  }
});

test('el reporte real de la línea base (0 altas) pasa', () => {
  const r = report([
    { pluginid: '10055', riskcode: '2', confidence: '3' },
    { pluginid: '90003', riskcode: '2', confidence: '3' },
    { pluginid: '10031', riskcode: '0', confidence: '1' },
  ]);
  assert.equal(blockingHighAlerts(r, parseRules(readFileSync(RULES_PATH, 'utf8'))).length, 0);
});
