#!/usr/bin/env node
// Gate DAST: rompe si el reporte JSON de ZAP trae alertas de riesgo ALTO (riskcode 3)
// que no estén aceptadas como IGNORE en .zap/rules.tsv.
// Uso: node scripts/eng-gates/zap-high-gate.mjs <zap-report.json> <rules.tsv>
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

const VALID_ACTIONS = new Set(['IGNORE', 'INFO', 'WARN', 'FAIL', 'OUTOFSCOPE']);

/** Lee rules.tsv → Map(pluginId → { action, reason }). Lanza si hay líneas inválidas. */
export function parseRules(text) {
  const rules = new Map();
  text.split(/\r?\n/).forEach((raw, i) => {
    const line = raw.trimEnd();
    if (!line || line.startsWith('#')) return;
    const [id, action, reason = ''] = line.split('\t');
    if (!/^\d+$/.test(id ?? '') || !VALID_ACTIONS.has(action)) {
      throw new Error(`rules.tsv línea ${i + 1} inválida (formato: id<TAB>ACCION<TAB>motivo)`);
    }
    if ((action === 'IGNORE' || action === 'OUTOFSCOPE') && !reason.trim()) {
      throw new Error(`rules.tsv línea ${i + 1}: ${action} sin motivo`);
    }
    rules.set(id, { action, reason: reason.trim() });
  });
  return rules;
}

/** Alertas de riesgo alto no aceptadas. confidence "0" = falso positivo marcado. */
export function blockingHighAlerts(report, rules) {
  const out = [];
  for (const site of report?.site ?? []) {
    for (const a of site.alerts ?? []) {
      if (String(a.riskcode) !== '3') continue;
      if (String(a.confidence) === '0') continue;
      const action = rules.get(String(a.pluginid))?.action;
      // OUTOFSCOPE acota URLs, no acepta el riesgo de toda la regla: solo IGNORE exceptúa.
      if (action === 'IGNORE') continue;
      out.push({
        pluginid: String(a.pluginid),
        name: a.name ?? a.alert ?? '?',
        count: Number(a.count ?? a.instances?.length ?? 0),
        site: site['@name'] ?? '?',
      });
    }
  }
  return out;
}

export function runGate(reportPath, rulesPath) {
  const rules = parseRules(readFileSync(rulesPath, 'utf8'));
  const report = JSON.parse(readFileSync(reportPath, 'utf8'));
  if (!Array.isArray(report?.site) || report.site.length === 0) {
    console.error('ZAP gate FAIL — el reporte no trae ningún sitio escaneado; no se puede evaluar.');
    return 1;
  }
  const blocking = blockingHighAlerts(report, rules);
  if (blocking.length) {
    console.error(`ZAP gate FAIL — ${blocking.length} alerta(s) de riesgo ALTO no aceptadas:`);
    for (const b of blocking) console.error(`  [${b.pluginid}] ${b.name} x${b.count} (${b.site})`);
    console.error('Corrige el hallazgo o, si es falso positivo, márcalo IGNORE con motivo en .zap/rules.tsv.');
    return 1;
  }
  console.log('ZAP gate OK — 0 alertas de riesgo ALTO sin aceptar.');
  return 0;
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const [reportPath, rulesPath] = process.argv.slice(2);
  if (!reportPath || !rulesPath) {
    console.error('Uso: zap-high-gate.mjs <zap-report.json> <rules.tsv>');
    process.exit(2);
  }
  process.exit(runGate(reportPath, rulesPath));
}
