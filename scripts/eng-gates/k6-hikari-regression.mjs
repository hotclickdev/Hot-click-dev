#!/usr/bin/env node
/**
 * S6 — Weekly k6 / Hikari regression.
 * Mide GET /api/health en K6_BASE_URL de staging. Nunca pega prod sin K6_ALLOW_PRODUCTION.
 * Si no midió (sin URL, URL de prod negada o ninguna respuesta correcta) la corrida FALLA:
 * un verde significa que la aplicación contestó. Issue si no midió o si p95/error > baseline.
 */

import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, join } from 'node:path';
import {
  HIKARI_METRICS_REL,
  HIKARI_PROPS_REL,
  K6_BASELINE_REL,
  K6_SMOKE_REL,
  LOADTEST_SCRIPTS,
  REPO_ROOT,
  SKIP_LABELS,
  compareToBaseline,
  hasLabel,
  loadBaseline,
  mergeScriptThresholds,
  parseHikariMetricFields,
  parseHikariPoolSize,
  parseK6Summary,
  percentile,
  readRepo,
  resolveK6Target,
  safeHost,
  writeGithubOutput,
} from './ola6-lib.mjs';
import { upsertIssue } from './ola6-github.mjs';

export function collectScriptThresholds(readFile = readRepo) {
  const sources = LOADTEST_SCRIPTS
    .map((path) => ({ path, text: readFile(path) }))
    .filter((item) => item.text);
  return mergeScriptThresholds(sources);
}

export function runNodeSmoke(baseUrl, { fetchImpl = fetch, times = 8 } = {}) {
  const durations = [];
  let fails = 0;
  return (async () => {
    for (let i = 0; i < times; i += 1) {
      const started = Date.now();
      try {
        const res = await fetchImpl(`${baseUrl}/api/health`);
        durations.push(Date.now() - started);
        if (res.status !== 200) fails += 1;
      } catch {
        durations.push(Date.now() - started);
        fails += 1;
      }
    }
    return {
      tool: 'node-smoke',
      p95_ms: percentile(durations, 95),
      error_rate: fails / times,
      requests: times,
    };
  })();
}

export function runK6Smoke(baseUrl, { runner = defaultK6, script = join(REPO_ROOT, K6_SMOKE_REL) } = {}) {
  return runner(baseUrl, script);
}

// k6 sale con 99 cuando se cruzan los umbrales: el resumen existe y es la medición.
const K6_THRESHOLDS_FAILED = 99;

export function defaultK6(baseUrl, script, spawn = spawnSync) {
  const dir = mkdtempSync(join(tmpdir(), 'k6-s6-'));
  const summaryPath = join(dir, 'summary.json');
  const res = spawn('k6', [
    'run',
    '--quiet',
    '--summary-export', summaryPath,
    '-e', `BASE_URL=${baseUrl}`,
    script,
  ], {
    encoding: 'utf8',
    timeout: 60_000,
  });
  if (res.status !== 0 && res.error?.code === 'ENOENT') {
    return { ok: false, missing: true, metrics: null, error: 'k6 no instalado' };
  }
  if (res.status !== 0 && res.status !== K6_THRESHOLDS_FAILED) {
    return { ok: false, missing: false, metrics: null, error: (res.stderr || res.stdout || 'k6 failed').slice(0, 400) };
  }
  try {
    const summary = JSON.parse(readFileSync(summaryPath, 'utf8'));
    return { ok: true, missing: false, metrics: parseK6Summary(summary), error: '' };
  } catch (error) {
    return { ok: false, missing: false, metrics: null, error: error.message };
  }
}

export function hikariNotes(readFile = readRepo) {
  return {
    poolSize: parseHikariPoolSize(readFile(HIKARI_PROPS_REL)),
    fields: parseHikariMetricFields(readFile(HIKARI_METRICS_REL)),
    endpoint: 'GET /api/admin/observabilidad (ADMIN). S6 no lo pega: requiere JWT. F29 métricas Hikari en ObservabilityJvmMetrics.',
  };
}

export function buildS6IssueBody({ target, thresholds, baseline, comparison, hikari, ranAt, smoke, measured }) {
  const lines = [
    '## S6 — Weekly k6 / Hikari regression',
    '',
    `Última corrida: ${ranAt}`,
    '',
    `**Modo:** \`${target.mode}\` — ${target.reason}`,
    '',
    measured
      ? 'Alcance: solo `GET /api/health` con 1 usuario. No mide capacidad.'
      : '**NO SE MIDIÓ LA APLICACIÓN.** Esta corrida no dice nada sobre su estado ni su capacidad.',
    '',
    '### Umbrales parseados de scripts existentes',
    '',
    `p95 más estricto visto: **${thresholds.p95} ms**. error_rate más estricto: **${thresholds.errorRate}**.`,
    '',
    'Scripts:',
    ...thresholds.scripts.map((path) => `- \`${path}\``),
    '',
    '### Baseline (commiteado)',
    '',
    `- p95 ≤ **${baseline.p95_ms} ms**`,
    `- error_rate ≤ **${baseline.error_rate}**`,
    `- hikari_awaiting ≤ **${baseline.hikari_awaiting_max}** (S6 no lo mide)`,
    `- fuente: ${baseline.source || K6_BASELINE_REL}`,
    '',
    '### Smoke',
    '',
    smoke
      ? `tool=${smoke.tool || 'k6'} p95=${smoke.p95_ms}ms error_rate=${smoke.error_rate}`
      : 'No se corrió smoke.',
    comparison ? `\n${comparison.reason}` : '',
    '',
    '### Hikari (F29, solo lectura de código)',
    '',
    `- pool size en properties: **${hikari.poolSize ?? '—'}**`,
    `- campos MXBean: ${hikari.fields.join(', ') || '—'}`,
    `- ${hikari.endpoint}`,
    '',
    '### Cómo correr contra staging',
    '',
    '1. Secretos de repo: `K6_BASE_URL` (staging, p. ej. Render). **No** uses `https://hotclick.lat` ni `<IP_EC2_RESPALDO>`.',
    '2. Opcional: `K6_ALLOW_PRODUCTION=1` solo si un humano quiere pegar prod a propósito.',
    '3. Local: `k6 run -e BASE_URL=http://localhost:8080 performance/k6/k6-pos-checkout.js` (eso sí pega tu JVM local; no es CI).',
    '',
    'Este agente **no** fuerza deploy ni escribe en prod.',
  ];
  return lines.filter((line) => line !== '').join('\n');
}

export async function runK6Hikari({
  env = process.env,
  readFile = readRepo,
  smokeFn,
} = {}) {
  if (hasLabel(env.PR_LABELS, SKIP_LABELS.k6) || env.SKIP_K6_HIKARI === '1') {
    return { skipped: true, shouldIssue: false, reason: `Label ${SKIP_LABELS.k6}` };
  }
  const target = resolveK6Target(env);
  const thresholds = collectScriptThresholds(readFile);
  const baseline = loadBaseline(readFile(K6_BASELINE_REL));
  const hikari = hikariNotes(readFile);
  const smoke = target.mode === 'staging' ? await runSmoke(target.url, smokeFn) : null;

  // Sin una sola respuesta correcta, p95 y error_rate no describen a la aplicación.
  const measured = Boolean(smoke) && smoke.requests !== 0 && smoke.error_rate < 1;
  const comparison = measured ? compareToBaseline(smoke, baseline) : null;
  const notMeasuredWhy = smoke
    ? `ninguna respuesta correcta de ${safeHost(target.url)}`
    : target.reason;

  return {
    skipped: false,
    measured,
    shouldIssue: !measured || comparison.over,
    target,
    thresholds,
    baseline,
    hikari,
    smoke,
    comparison,
    reason: measured ? comparison.reason : `NO SE MIDIÓ: ${notMeasuredWhy}`,
  };
}

async function runSmoke(url, smokeFn) {
  if (smokeFn) return smokeFn(url);
  const k6 = runK6Smoke(url);
  if (k6.ok && k6.metrics) return { tool: 'k6', ...k6.metrics };
  return runNodeSmoke(url);
}

async function main() {
  const result = await runK6Hikari();
  if (result.skipped) {
    console.log(`::warning title=S6 no midió::Omitido por ${result.reason}`);
    writeGithubOutput({ skipped: 'true' });
    return;
  }
  const body = buildS6IssueBody({ ...result, ranAt: new Date().toISOString() });
  console.log(`S6 ${result.shouldIssue ? 'ISSUE' : 'OK'} ${result.reason}`);
  if (!result.measured) {
    console.log(`::error title=S6 no midió la aplicación::${result.reason}`);
    process.exitCode = 1;
  }
  writeGithubOutput({
    skipped: 'false',
    issue: result.shouldIssue ? 'true' : 'false',
    mode: result.target.mode,
    measured: result.measured ? 'true' : 'false',
  });
  if (result.shouldIssue) {
    upsertIssue({
      title: '[S6] k6 / Hikari regression (baseline + smoke)',
      marker: 'hotclick-s6-k6-hikari',
      labels: ['eng-agent', 'perf'],
      body,
    });
  }
}

if (basename(process.argv[1] || '') === 'k6-hikari-regression.mjs') {
  main().catch((error) => {
    console.error(error);
    process.exitCode = 1;
  });
}
