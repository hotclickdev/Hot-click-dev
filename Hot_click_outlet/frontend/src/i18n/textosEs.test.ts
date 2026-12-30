import { existsSync, readFileSync, statSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import es from './locales/es.json'
import * as inicio from './textosEsInicio'
import * as resto from './textosEsResto'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const GRUPOS = Object.keys(es)

/** Archivos cuyas cargas diferidas pasan por `lazyConTextos`: lo que baja por ahí ya trae todos los textos. */
const PUERTAS = ['app/AppRoutes.tsx', 'app/AdminRoleSwitch.tsx', 'app/PlataformaAcceso.tsx', 'app/CajaShell.tsx', 'app/routeGuards.tsx']

function comoArchivo(ruta: string): string | null {
  const opciones = [ruta, `${ruta}.ts`, `${ruta}.tsx`, `${ruta}/index.ts`, `${ruta}/index.tsx`]
  return opciones.find((x) => /\.tsx?$/.test(x) && existsSync(x) && statSync(x).isFile()) ?? null
}

function resolver(desde: string, id: string): string | null {
  if (id.startsWith('@/')) return comoArchivo(resolve(src, id.slice(2)))
  return id.startsWith('.') ? comoArchivo(resolve(dirname(desde), id)) : null
}

/** Todo lo que se puede ejecutar sin haber pasado por una página con `lazyConTextos`. */
function modulosSinResto(): string[] {
  const vistos = new Set<string>()
  const puertas = PUERTAS.map((p) => resolve(src, p))
  const cola = [resolve(src, 'main.tsx')]
  while (cola.length > 0) {
    const archivo = cola.pop()!
    if (vistos.has(archivo)) continue
    vistos.add(archivo)
    const fuente = readFileSync(archivo, 'utf8').replace(/^\s*(import|export) type [^\n]*$/gm, '')
    const ids = [...fuente.matchAll(/(?:from|import)\s+'([^']+)'/g)].map((m) => m[1])
    const diferidos = puertas.includes(archivo) ? /= lazy\(\(\) => import\('([^']+)'\)/g : /import\('([^']+)'\)/g
    ids.push(...[...fuente.matchAll(diferidos)].map((m) => m[1]))
    for (const id of ids) {
      const destino = resolver(archivo, id)
      if (destino && !destino.endsWith('textosEsResto.ts')) cola.push(destino)
    }
  }
  return [...vistos]
}

describe('textos en español divididos entre el arranque y el resto', () => {
  it('cada grupo de es.json está en uno solo de los dos archivos', () => {
    const enInicio = Object.keys(inicio)
    const enResto = Object.keys(resto)
    expect([...enInicio, ...enResto].sort()).toEqual([...GRUPOS].sort())
  })

  it('lo que carga sin `lazyConTextos` solo usa grupos del arranque (si no, se vería la clave)', () => {
    const modulos = modulosSinResto()
    // El recorrido llega de verdad al inicio, al catálogo y a la ficha.
    for (const pagina of ['HomePage', 'ProductsPage', 'ProductDetailPage']) {
      expect(modulos.some((m) => m.endsWith(`${pagina}.tsx`))).toBe(true)
    }
    const faltantes: string[] = []
    for (const archivo of modulos) {
      const fuente = readFileSync(archivo, 'utf8').replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '')
      for (const m of fuente.matchAll(/['"`]([A-Za-z0-9]+)\.[A-Za-z0-9_$]/g)) {
        if (m[1] in resto) faltantes.push(`${m[1]} en ${archivo.slice(src.length + 1)}`)
      }
    }
    expect([...new Set(faltantes)], 'Pasá el grupo a textosEsInicio.ts o cargá esa página con lazyConTextos').toEqual([])
  })
})
