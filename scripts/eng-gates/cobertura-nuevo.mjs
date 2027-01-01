#!/usr/bin/env node
// Cobertura del código nuevo. Por defecto en modo aviso: nunca hace fallar el CI.
// Uso: node scripts/eng-gates/cobertura-nuevo.mjs --jacoco <jacoco.xml> | --lcov <lcov.info> [--base HEAD^1]
//      [--minimo <porcentaje>] [--lineas-minimas <n>]
// Con --minimo sale con error si el código nuevo queda por debajo (o si falta el reporte).
// Los cambios con menos de --lineas-minimas líneas medibles no se exigen: el porcentaje salta mucho.
import { execFileSync } from 'node:child_process';
import { appendFileSync, existsSync, readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

const RAIZ_JAVA = 'Hot_click_outlet/src/main/java';
const RAIZ_WEB = 'Hot_click_outlet/frontend';
const MINIMO_SUGERIDO = 60;
const LINEAS_MINIMAS = 20;

/** Líneas agregadas o cambiadas por archivo, a partir de `git diff --unified=0`. */
export function lineasNuevas(diff) {
  const porArchivo = new Map();
  let archivo = null;
  for (const linea of diff.split('\n')) {
    if (linea.startsWith('+++ ')) {
      archivo = linea.startsWith('+++ b/') ? linea.slice(6).trim() : null;
      continue;
    }
    const bloque = /^@@ -\S+ \+(\d+)(?:,(\d+))? @@/.exec(linea);
    if (!bloque || !archivo) continue;
    const inicio = Number(bloque[1]);
    const cantidad = bloque[2] === undefined ? 1 : Number(bloque[2]);
    if (!porArchivo.has(archivo)) porArchivo.set(archivo, new Set());
    for (let i = 0; i < cantidad; i += 1) porArchivo.get(archivo).add(inicio + i);
  }
  return porArchivo;
}

/** Map<ruta del repo, Map<línea, cubierta>> desde el XML de JaCoCo. */
export function leerJacoco(xml) {
  const reporte = new Map();
  for (const [, paquete, cuerpo] of xml.matchAll(/<package name="([^"]*)">(.*?)<\/package>/gs)) {
    for (const [, nombre, lineas] of cuerpo.matchAll(/<sourcefile name="([^"]*)">(.*?)<\/sourcefile>/gs)) {
      const cubiertas = new Map();
      for (const [, nr, ci] of lineas.matchAll(/<line nr="(\d+)" mi="\d+" ci="(\d+)"/g)) {
        cubiertas.set(Number(nr), Number(ci) > 0);
      }
      reporte.set(`${RAIZ_JAVA}/${paquete}/${nombre}`, cubiertas);
    }
  }
  return reporte;
}

/** Map<ruta del repo, Map<línea, cubierta>> desde lcov.info del sitio. */
export function leerLcov(texto) {
  const reporte = new Map();
  let cubiertas = null;
  for (const linea of texto.split('\n')) {
    if (linea.startsWith('SF:')) {
      cubiertas = new Map();
      reporte.set(`${RAIZ_WEB}/${linea.slice(3).trim().replaceAll('\\', '/')}`, cubiertas);
    } else if (linea.startsWith('DA:') && cubiertas) {
      const [nr, veces] = linea.slice(3).split(',');
      cubiertas.set(Number(nr), Number(veces) > 0);
    }
  }
  return reporte;
}

export function medir(nuevas, reporte) {
  let total = 0;
  let cubiertas = 0;
  const archivos = [];
  for (const [archivo, lineas] of nuevas) {
    const datos = reporte.get(archivo);
    if (!datos) continue;
    const medibles = [...lineas].filter((nr) => datos.has(nr));
    if (medibles.length === 0) continue;
    const sinCubrir = medibles.filter((nr) => !datos.get(nr));
    total += medibles.length;
    cubiertas += medibles.length - sinCubrir.length;
    archivos.push({ archivo, medibles: medibles.length, sinCubrir });
  }
  return { total, cubiertas, archivos };
}

export function resumen({ total, cubiertas, archivos }, titulo) {
  if (total === 0) return `### Cobertura del código nuevo (${titulo})\n\nEl cambio no tiene líneas medibles.\n`;
  const porcentaje = (100 * cubiertas) / total;
  const filas = archivos
    .filter((a) => a.sinCubrir.length > 0)
    .sort((a, b) => b.sinCubrir.length - a.sinCubrir.length)
    .slice(0, 20)
    .map((a) => `| \`${a.archivo}\` | ${a.sinCubrir.length} de ${a.medibles} | ${a.sinCubrir.slice(0, 15).join(', ')} |`);
  const nota = porcentaje < MINIMO_SUGERIDO ? ` Por debajo del ${MINIMO_SUGERIDO} % sugerido (solo aviso).` : '';
  const tabla = filas.length ? `\n| Archivo | Sin cubrir | Líneas |\n|---|---|---|\n${filas.join('\n')}\n` : '';
  return `### Cobertura del código nuevo (${titulo})\n\n**${porcentaje.toFixed(1)} %** (${cubiertas} de ${total} líneas).${nota}\n${tabla}`;
}

/** Sin mínimo, o con muy pocas líneas medibles, no se exige nada. */
export function cumple({ total, cubiertas }, minimo, lineasMinimas = LINEAS_MINIMAS) {
  if (minimo === undefined || total === 0 || total < lineasMinimas) return true;
  return (100 * cubiertas) / total >= minimo;
}

/** Cobertura total de líneas del reporte, haya o no cambiado cada una. */
export function resumenTotal(reporte, titulo) {
  let total = 0;
  let cubiertas = 0;
  for (const lineas of reporte.values()) {
    total += lineas.size;
    for (const cubierta of lineas.values()) if (cubierta) cubiertas += 1;
  }
  if (total === 0) return `### Cobertura total (${titulo})\n\nEl reporte no tiene líneas medibles.\n`;
  const porcentaje = (100 * cubiertas) / total;
  return `### Cobertura total (${titulo})\n\n**${porcentaje.toFixed(1)} %** (${cubiertas} de ${total} líneas).\n`;
}

/** Suma varios reportes (uno por tanda): la línea queda cubierta si la cubre cualquiera. */
export function unirReportes(reportes) {
  const unido = new Map();
  for (const reporte of reportes) {
    for (const [archivo, lineas] of reporte) {
      if (!unido.has(archivo)) unido.set(archivo, new Map());
      const destino = unido.get(archivo);
      for (const [nr, cubierta] of lineas) destino.set(nr, cubierta || destino.get(nr) === true);
    }
  }
  return unido;
}

function argumentos(nombre) {
  return process.argv.flatMap((valor, i) => (valor === nombre && process.argv[i + 1] ? [process.argv[i + 1]] : []));
}

function argumento(nombre) {
  return argumentos(nombre)[0];
}

function numero(nombre) {
  const valor = argumento(nombre);
  return valor === undefined ? undefined : Number(valor);
}

function principal() {
  const jacoco = argumentos('--jacoco');
  const lcov = argumentos('--lcov');
  const minimo = numero('--minimo');
  const rutas = jacoco.length ? jacoco : lcov;
  const faltantes = rutas.filter((r) => !existsSync(r));
  if (rutas.length === 0 || faltantes.length > 0) {
    const nivel = minimo === undefined ? 'warning' : 'error';
    console.log(`::${nivel}::No hay reporte de cobertura (${faltantes.join(', ') || 'sin ruta'}).`);
    if (minimo !== undefined) process.exitCode = 1;
    return;
  }
  const base = argumento('--base') ?? 'HEAD^1';
  const diff = execFileSync('git', ['diff', '--unified=0', '--no-color', base, 'HEAD'], {
    encoding: 'utf8',
    maxBuffer: 256 * 1024 * 1024,
  });
  const leer = jacoco.length ? leerJacoco : leerLcov;
  const reporte = unirReportes(rutas.map((r) => leer(readFileSync(r, 'utf8'))));
  const titulo = jacoco.length ? 'Java' : 'sitio';
  const medicion = medir(lineasNuevas(diff), reporte);
  const nuevo = resumen(medicion, titulo);
  // El total del sitio ya lo imprime Vitest; el de Java no sale en ningún otro lado.
  const texto = jacoco.length ? `${resumenTotal(reporte, titulo)}\n${nuevo}` : nuevo;
  console.log(texto);
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, texto);
  if (!cumple(medicion, minimo, numero('--lineas-minimas'))) {
    console.log(`::error::La cobertura del código nuevo no llega al ${minimo} % exigido.`);
    process.exitCode = 1;
  }
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) principal();
