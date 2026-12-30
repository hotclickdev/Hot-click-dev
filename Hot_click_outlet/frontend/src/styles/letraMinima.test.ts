import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * Compuerta de letra mínima: lo que se debe leer va de 12 px para arriba.
 * En master (5d3152e84f) había 279 usos de text-[8px] a text-[11px] en 148
 * archivos .tsx (278 líneas: una línea tiene dos usos; aquí se cuenta cada
 * uso). Esos usos no se corrigen aquí; solo se evita que el número suba.
 * Si el total baja, la prueba sigue pasando: baja el TOPE en ese mismo
 * cambio para que la compuerta no vuelva a crecer.
 */
const TOPE = 279

function contarLetraChica(texto: string): number {
  return [...texto.matchAll(/text-\[(?:8|9|10|11)px\]/g)].length
}

const SRC = fileURLToPath(new URL('../', import.meta.url))
const SRC_BARRA = SRC.replaceAll('\\', '/')

function recorrer(dir: string): string[] {
  const rutas: string[] = []
  for (const entrada of readdirSync(dir, { withFileTypes: true })) {
    const completa = path.join(dir, entrada.name)
    if (entrada.isDirectory()) rutas.push(...recorrer(completa))
    else if (entrada.name.endsWith('.tsx')) rutas.push(completa)
  }
  return rutas
}

const esPrueba = (ruta: string) => /(^|\/)__tests__(\/|$)/.test(ruta) || /\.(test|spec)\.tsx$/.test(ruta)

const usosPorArchivo = recorrer(SRC)
  .filter(ruta => !esPrueba(ruta.replaceAll('\\', '/')))
  .map(ruta => ({
    archivo: ruta.replaceAll('\\', '/').slice(SRC_BARRA.length),
    usos: contarLetraChica(readFileSync(ruta, 'utf8')),
  }))
  .filter(archivo => archivo.usos > 0)

const total = usosPorArchivo.reduce((suma, archivo) => suma + archivo.usos, 0)

describe('letra mínima: text-[8px] a text-[11px] no puede aumentar', () => {
  it('cada uso cuenta, con o sin prefijo, y 12 px no cuenta', () => {
    expect(contarLetraChica('<span className="text-[10px]">a</span><b className="text-[11px]">b</b>')).toBe(2)
    expect(contarLetraChica('<p className="lg:text-[11px]">hola</p>')).toBe(1)
    expect(contarLetraChica('<p className="text-[12px]">hola</p>')).toBe(0)
  })

  it('el total de la aplicación no supera el tope fijado en master', () => {
    const peores = [...usosPorArchivo].sort((a, b) => b.usos - a.usos).slice(0, 10)
    const mensaje = [
      `La letra de menos de 12 px creció: hay ${total} usos de text-[8px] a text-[11px] y el tope es ${TOPE}.`,
      'Los 10 archivos con más usos:',
      ...peores.map(archivo => `  - ${archivo.archivo}: ${archivo.usos}`),
      'Regla: lo que se debe leer va de 12 px para arriba; no agregues tamaños de 8 a 11 px.',
    ].join('\n')
    expect(total, mensaje).toBeLessThanOrEqual(TOPE)
  })
})
