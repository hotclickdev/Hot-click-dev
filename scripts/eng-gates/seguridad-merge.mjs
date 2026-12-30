/**
 * Gate al merge: lista de amenazas, registro de pentest,
 * args de tenant en el copilot, test nominal si cambia Stripe y
 * datos de acceso (IP pública, llave SSH) en líneas nuevas de docs o config.
 */

import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { appendGithubOutput, gitChangedFiles, listFiles, parseLabels } from './lib.mjs';

export const AMENAZAS_DOC = 'docs/security/amenazas-activas.md';
export const PENTEST_DOC = 'docs/security/pentest.md';
export const SKIP_LABEL = 'skip-seguridad-merge';
export const PENTEST_MAX_AGE_DAYS = 180;
export const PENTEST_ALCANCE = ['login', 'tenant', 'stripe', 'copilot'];

const TENANT_ARG = /"(?:empresaId|empresa_id|tenantId|fk_id_empresa)"/;

export function isSuperficieSeguridad(path) {
  const p = normalize(path);
  if (!p.includes('/src/main/java/') || !p.endsWith('.java')) return false;
  return (
    p.includes('/com/hotclick/security/') ||
    p.includes('/service/stripe/') ||
    p.includes('/service/copilot/') ||
    p.endsWith('/AiCopilotController.java') ||
    p.endsWith('/AiCopilotService.java') ||
    p.endsWith('/CompanyScope.java') ||
    /\/Stripe[^/]*\.java$/.test(p)
  );
}

export function isStripeMain(path) {
  const p = normalize(path);
  return p.includes('/src/main/java/') && (p.includes('/service/stripe/') || /\/Stripe[^/]*\.java$/.test(p));
}

export function isCopilotArgFile(path) {
  const p = normalize(path);
  return (
    p.includes('/service/copilot/') ||
    p.endsWith('/AiCopilotController.java') ||
    p.endsWith('/AiCopilotService.java') ||
    p.endsWith('/AiChatRequest.java')
  ) && p.includes('/src/main/java/') && p.endsWith('.java');
}

export function evaluateAmenazas(changedFiles) {
  const touched = changedFiles.filter(isSuperficieSeguridad);
  if (!touched.length) return { ok: true, reason: 'ninguna superficie de auth, tenant, Stripe o copilot' };
  if (changedFiles.includes(AMENAZAS_DOC)) {
    return { ok: true, reason: `amenazas actualizadas (${touched.length} archivos)` };
  }
  return {
    ok: false,
    reason: `cambiaron ${touched.length} archivos de auth, tenant, Stripe o copilot sin ${AMENAZAS_DOC}`,
  };
}

export function evaluateStripeTests({ changedFiles, testFiles }) {
  const touched = changedFiles.filter(isStripeMain);
  if (!touched.length) return { ok: true, reason: 'Stripe no cambió' };
  const hasTest = testFiles.some((file) => /Stripe.*Test|Webhook.*Test/i.test(file));
  if (!hasTest) {
    return { ok: false, reason: 'cambió Stripe y no hay *Stripe*Test* ni *Webhook*Test*' };
  }
  return { ok: true, reason: 'hay test nominal de Stripe o webhook' };
}

export function scanCopilotTenantArgs(files) {
  const hits = [];
  for (const file of files) {
    const lines = String(file.text).split(/\r?\n/);
    lines.forEach((line, index) => {
      if (TENANT_ARG.test(line)) hits.push(`${file.path}:${index + 1}`);
    });
  }
  if (!hits.length) return { ok: true, reason: 'el copilot no declara empresaId en argumentos' };
  return { ok: false, reason: `argumento de tenant en tool o request: ${hits.join(', ')}` };
}

export function evaluatePentest(text, now = new Date()) {
  const fields = parsePentest(text);
  if (fields.estado === 'pendiente') {
    return { ok: true, reason: 'pentest pendiente: no bloquea el merge. Un release de estas superficies exige vigente' };
  }
  if (fields.estado !== 'vigente') {
    return { ok: false, reason: 'estado debe ser pendiente o vigente' };
  }
  if (!/^\d{4}-\d{2}-\d{2}$/.test(fields.fecha || '')) {
    return { ok: false, reason: 'vigente exige fecha YYYY-MM-DD' };
  }
  const fecha = new Date(`${fields.fecha}T00:00:00Z`);
  const ageDays = (now.getTime() - fecha.getTime()) / 86_400_000;
  if (Number.isNaN(fecha.getTime()) || ageDays < 0) return { ok: false, reason: 'fecha de pentest inválida' };
  if (ageDays > PENTEST_MAX_AGE_DAYS) return { ok: false, reason: 'la pasada tiene más de 180 días' };
  const alcance = (fields.alcance || '').toLowerCase();
  const missing = PENTEST_ALCANCE.filter((item) => !alcance.includes(item));
  if (missing.length) return { ok: false, reason: `alcance incompleto: ${missing.join(', ')}` };
  if (fields['altos-abiertos'] !== '0') return { ok: false, reason: 'vigente exige altos-abiertos: 0' };
  return { ok: true, reason: `pentest vigente ${fields.fecha}` };
}

export function parsePentest(text) {
  const fields = {};
  for (const line of String(text).split(/\r?\n/)) {
    const match = line.match(/^(estado|fecha|alcance|altos-abiertos):\s*(.*)$/);
    if (match) fields[match[1]] = match[2].trim();
  }
  return fields;
}

// ── Datos de acceso en el repo público ──────────────────────────────────────
// Solo mira líneas AGREGADAS en docs, config y scripts (.md, .yml, .json, .xml,
// .html, .js/.ts/.mjs, nginx, Dockerfile, .env…). Quedan fuera Java, frontend/src,
// pruebas, static/ y lockfiles, que usan IPs de ejemplo. Nunca reimprime el
// valor: reporta archivo:línea y tipo.
// Armado por partes para que el propio gate no aparezca como línea omitida.
export const DATOS_ACCESO_OK = ['datos', 'acceso', 'ok'].join('-');
const DOC_CONFIG =
  /\.(md|mdx|txt|ya?ml|json|toml|ini|conf|cfg|env|properties|sh|ps1|cmd|bat|xml|html?|[cm]?js|[cm]?ts)$|(^|\/)(Dockerfile[^/]*|\.env[^/]*|nginx[^/]*|sites-(?:available|enabled)\/[^/]+|conf\.d\/[^/]+)$/i;
// El lookahead deja pasar el punto de fin de frase y sigue excluyendo versiones de 5+ partes.
const IPV4 = /(?<![\w.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?!\w|\.\d)/g;
const LLAVE = /(?:[\w.-]+\.(?:pem|ppk)\b|\bid_(?:rsa|ed25519|ecdsa)\b|\bssh\s+-i\s+(?!["']?<))/i;
const CERT_TLS = /\b(?:localhost[\w.-]*|fullchain|privkey|cert|chain)\.pem\b/gi;
const RESOLVERS = new Set(['1.1.1.1', '1.0.0.1', '8.8.8.8', '8.8.4.4', '9.9.9.9']);

export function isDocOConfig(path) {
  const p = normalize(path);
  if (p.includes('/src/test/') || p.includes('/frontend/src/') || /\.test\./.test(p)) return false;
  if (p.startsWith('Hot_click_outlet/src/main/resources/static/') || /(^|\/)(pnpm-lock\.yaml|package-lock\.json)$/.test(p)) return false;
  return DOC_CONFIG.test(p);
}

export function isIpv4Publica(octets) {
  const [a, b, c] = octets.map(Number);
  if (octets.some((o) => Number(o) > 255)) return false;
  if (a === 0 || a === 10 || a === 127 || a >= 224) return false;
  if (a === 169 && b === 254) return false;
  if (a === 172 && b >= 16 && b <= 31) return false;
  if (a === 192 && b === 168) return false;
  if (a === 100 && b >= 64 && b <= 127) return false;
  // Rangos de documentación (RFC 5737): sirven para ejemplos.
  if ((a === 192 && b === 0 && c === 2) || (a === 198 && b === 51 && c === 100) || (a === 203 && b === 0 && c === 113)) return false;
  return true;
}

/** Ruta de la cabecera `+++ b/x` o `+++ "b/x"` (nombres con tildes u otros caracteres). */
export function pathDeCabecera(raw) {
  let rest = raw.slice(4).trim();
  if (rest.startsWith('"') && rest.endsWith('"')) rest = rest.slice(1, -1).replace(/\\"/g, '"');
  return rest.startsWith('b/') ? rest.slice(2) : null;
}

/** Recorre un diff unificado y devuelve hallazgos {path, line, tipo} sin el valor. */
export function scanDatosAcceso(diffText) {
  return scanDatosAccesoDetalle(diffText).hits;
}

/** Igual que scanDatosAcceso, más las líneas que usaron el marcador de omisión. */
export function scanDatosAccesoDetalle(diffText) {
  const hits = [];
  const omitidas = [];
  let path = null;
  let line = 0;
  for (const raw of String(diffText).split(/\r?\n/)) {
    if (raw.startsWith('+++ ')) {
      path = pathDeCabecera(raw);
      continue;
    }
    const hunk = raw.match(/^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@/);
    if (hunk) {
      line = Number(hunk[1]);
      continue;
    }
    if (!path || raw.startsWith('--- ')) continue;
    if (raw.startsWith('+')) {
      const text = raw.slice(1);
      if (isDocOConfig(path) && text.includes(DATOS_ACCESO_OK)) {
        omitidas.push({ path, line });
      } else if (isDocOConfig(path)) {
        for (const m of text.matchAll(IPV4)) {
          if (!RESOLVERS.has(m[0]) && isIpv4Publica(m.slice(1, 5))) {
            hits.push({ path, line, tipo: 'IP pública' });
            break;
          }
        }
        if (LLAVE.test(text.replace(CERT_TLS, ''))) hits.push({ path, line, tipo: 'llave SSH' });
      }
      line += 1;
    } else if (!raw.startsWith('-')) {
      line += 1;
    }
  }
  return { hits, omitidas };
}

export function evaluateDatosAcceso(diffText) {
  const { hits, omitidas } = scanDatosAccesoDetalle(diffText);
  if (!hits.length) {
    const nota = omitidas.length
      ? ` (${omitidas.length} línea(s) con ${DATOS_ACCESO_OK}: ${omitidas.slice(0, 20).map((o) => `${o.path}:${o.line}`).join(', ')})`
      : '';
    return { ok: true, reason: `sin IP pública ni llave SSH en líneas nuevas de docs o config${nota}`, omitidas };
  }
  const list = hits.slice(0, 20).map((h) => `${h.path}:${h.line} (${h.tipo})`).join(', ');
  return {
    ok: false,
    reason: `datos de acceso en el repo público: ${list}. Usá <IP_SERVIDOR>, <USUARIO_SSH> o <LLAVE_SSH>; si es un ejemplo, usá 203.0.113.x o marcá la línea con ${DATOS_ACCESO_OK}`,
  };
}

export function evaluateSeguridadMerge({ changedFiles, testFiles, pentestText, copilotFiles, skip, diffText = '' }) {
  if (skip) return { ok: true, reason: `label ${SKIP_LABEL}` };
  const checks = [
    evaluateAmenazas(changedFiles),
    evaluateStripeTests({ changedFiles, testFiles }),
    scanCopilotTenantArgs(copilotFiles),
    evaluatePentest(pentestText),
    evaluateDatosAcceso(diffText),
  ];
  const failed = checks.find((check) => !check.ok);
  if (failed) return failed;
  return { ok: true, reason: checks.map((check) => check.reason).join(' | ') };
}

function normalize(path) {
  return String(path).replaceAll('\\', '/');
}

function gitAddedDiff(base, head) {
  return execFileSync('git', ['-c', 'core.quotePath=false', 'diff', '-U0', '--no-color', '--diff-filter=AMR', `${base}...${head}`], {
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024,
  });
}

function readCopilotFiles() {
  return listFiles('Hot_click_outlet/src/main/java', (file) => isCopilotArgFile(file)).map((file) => ({
    path: file,
    text: readFileSync(file, 'utf8'),
  }));
}

function main() {
  const labels = parseLabels(process.env.PR_LABELS);
  const skip = labels.includes(SKIP_LABEL);
  const base = process.env.BASE_SHA || '';
  const head = process.env.HEAD_SHA || '';
  const noRange = !base || !head || /^0+$/.test(base);
  const changedFiles = noRange ? [] : gitChangedFiles(base, head);
  const diffText = noRange ? '' : gitAddedDiff(base, head);
  const testFiles = listFiles('Hot_click_outlet/src/test', (file) => file.endsWith('.java'));
  const verdict = evaluateSeguridadMerge({
    changedFiles,
    testFiles,
    pentestText: readFileSync(PENTEST_DOC, 'utf8'),
    copilotFiles: readCopilotFiles(),
    skip,
    diffText,
  });
  const { omitidas } = scanDatosAccesoDetalle(diffText);
  for (const o of omitidas) console.log(`Aviso: ${DATOS_ACCESO_OK} en ${o.path}:${o.line} (revisar a mano)`);
  if (noRange && !skip) {
    console.log('Sin rango de diff: se omite la lista de amenazas y el test de Stripe.');
  }
  console.log(`Seguridad al merge: ${verdict.ok ? 'PASS' : 'FAIL'} — ${verdict.reason}`);
  appendGithubOutput({ ok: verdict.ok ? 'true' : 'false', reason: verdict.reason });
  process.exit(verdict.ok ? 0 : 1);
}

const isDirectRun = process.argv[1] && normalize(process.argv[1]).endsWith('seguridad-merge.mjs');
if (isDirectRun) main();
