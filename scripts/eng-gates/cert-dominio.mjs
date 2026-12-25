#!/usr/bin/env node
/**
 * Monitor de vencimientos: certificado TLS y registro del dominio.
 * - Certificado: se conecta por TLS al dominio y lee la fecha de vencimiento
 *   (también falla si la cadena no es válida o el nombre no coincide).
 * - Dominio: consulta RDAP (rdap.org redirige al registro del TLD). Si el TLD
 *   no publica RDAP, usa DOMINIO_VENCE_MANUAL (AAAA-MM-DD) si existe.
 * Avisa con un Issue (marcador fijo, se actualiza) y por Telegram si hay
 * secretos. Sin MONITOR_DOMINIO no le pega a ningún host.
 */
import tls from 'node:tls';
import { basename } from 'node:path';
import { sendTelegram, upsertIssue } from './ola3-github.mjs';

const DIA = 86_400_000;

export function diasHasta(fecha, ahora = new Date()) {
  if (!fecha || Number.isNaN(fecha.getTime())) return null;
  return Math.floor((fecha.getTime() - ahora.getTime()) / DIA);
}

export function evaluar({ certDias, certError, dominioDias, avisoCert = 21, avisoDominio = 45 }) {
  const problemas = [];
  if (certError) problemas.push(`Certificado TLS con error: ${certError}`);
  else if (certDias == null) problemas.push('No se pudo leer el vencimiento del certificado');
  else if (certDias < avisoCert) problemas.push(`El certificado vence en ${certDias} días (aviso a ${avisoCert})`);
  if (dominioDias == null) problemas.push('No se pudo saber cuándo vence el dominio (RDAP sin dato y sin DOMINIO_VENCE_MANUAL)');
  else if (dominioDias < avisoDominio) problemas.push(`El dominio vence en ${dominioDias} días (aviso a ${avisoDominio})`);
  // «Sin dato del dominio» es aviso suave; vencimientos reales y errores de TLS son urgentes.
  const urgente = problemas.some((p) => !p.startsWith('No se pudo saber'));
  return { ok: problemas.length === 0, urgente, problemas };
}

export function vencimientoDesdeRdap(json) {
  const ev = (json?.events || []).find((e) => /expiration/i.test(e?.eventAction || ''));
  return ev ? new Date(ev.eventDate) : null;
}

export function rdapBaseParaTld(bootstrap, tld) {
  for (const [tlds, urls] of bootstrap?.services || []) {
    if ((tlds || []).includes(String(tld).toLowerCase())) {
      const u = (urls || []).find((x) => x.startsWith('https://')) || urls?.[0];
      return u ? (u.endsWith('/') ? u : `${u}/`) : null;
    }
  }
  return null;
}

function leerCertificado(host, timeoutMs = 15_000) {
  return new Promise((resolve) => {
    const s = tls.connect({ host, port: 443, servername: host, timeout: timeoutMs }, () => {
      const c = s.getPeerCertificate();
      const err = s.authorized ? null : String(s.authorizationError || 'cadena no válida');
      s.end();
      resolve({ vence: c?.valid_to ? new Date(c.valid_to) : null, error: err });
    });
    s.on('timeout', () => { s.destroy(); resolve({ vence: null, error: 'tiempo de espera agotado' }); });
    s.on('error', (e) => resolve({ vence: null, error: e.code || e.message }));
  });
}

async function leerDominio(dominio) {
  const manual = (process.env.DOMINIO_VENCE_MANUAL || '').trim();
  const opciones = { headers: { accept: 'application/rdap+json', 'user-agent': 'rdap-check/1.0' }, signal: AbortSignal.timeout(20_000) };
  const urls = [];
  try {
    // Servidor RDAP oficial del TLD según el registro de IANA.
    const boot = await (await fetch('https://data.iana.org/rdap/dns.json', opciones)).json();
    const base = rdapBaseParaTld(boot, dominio.split('.').pop());
    if (base) urls.push(`${base}domain/${encodeURIComponent(dominio)}`);
  } catch { /* se prueba rdap.org */ }
  urls.push(`https://rdap.org/domain/${encodeURIComponent(dominio)}`);
  for (const url of urls) {
    try {
      const r = await fetch(url, opciones);
      if (!r.ok) continue;
      const f = vencimientoDesdeRdap(await r.json());
      if (f) return { vence: f, fuente: 'RDAP' };
    } catch { /* siguiente */ }
  }
  if (/^\d{4}-\d{2}-\d{2}$/.test(manual)) return { vence: new Date(`${manual}T00:00:00Z`), fuente: 'manual' };
  return { vence: null, fuente: 'ninguna' };
}

async function main() {
  const dominio = String(process.env.MONITOR_DOMINIO || '').trim().toLowerCase();
  if (!dominio) {
    console.log('::notice::MONITOR_DOMINIO no configurado; se saltea sin pegarle a ningún host.');
    return;
  }
  if (!/^[a-z0-9.-]+\.[a-z]{2,}$/.test(dominio)) throw new Error('MONITOR_DOMINIO inválido');
  const avisoCert = Number(process.env.CERT_DIAS_AVISO || 21);
  const avisoDominio = Number(process.env.DOMINIO_DIAS_AVISO || 45);
  const cert = await leerCertificado(dominio);
  const dom = await leerDominio(dominio);
  const certDias = diasHasta(cert.vence);
  const dominioDias = diasHasta(dom.vence);
  const v = evaluar({ certDias, certError: cert.error, dominioDias, avisoCert, avisoDominio });
  console.log(`cert: ${certDias ?? '?'} días${cert.error ? ` (error ${cert.error})` : ''}; dominio: ${dominioDias ?? '?'} días (fuente ${dom.fuente})`);
  if (v.ok) return;
  const body = [
    '## Vencimientos: certificado y dominio',
    '',
    `Última revisión: ${new Date().toISOString()}`,
    '',
    '| Qué | Días que faltan | Detalle |',
    '| --- | --- | --- |',
    `| Certificado TLS | ${certDias ?? '?'} | ${cert.error || (cert.vence ? cert.vence.toISOString().slice(0, 10) : 'sin dato')} |`,
    `| Registro del dominio | ${dominioDias ?? '?'} | fuente ${dom.fuente} |`,
    '',
    ...v.problemas.map((p) => `- ${p}`),
    '',
    'Qué hacer: docs/infra/monitoreo-externo.md (sección «Certificado y dominio»).',
  ].join('\n');
  upsertIssue({ title: '[monitor] vencimiento de certificado o dominio', marker: 'hotclick-cert-dominio', labels: ['outage', 'eng-agent'], body });
  if (v.urgente) sendTelegram(`[ALERTA] HotClick: ${v.problemas.join(' / ')}`);
}

if (basename(process.argv[1] || '') === 'cert-dominio.mjs') {
  main().catch((e) => { console.error(`cert-dominio: ${e.message}`); process.exit(1); });
}
