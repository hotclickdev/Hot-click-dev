import { describe, expect, it } from 'vitest'
import es from './es.json'
import en from './en.json'
import pt from './pt.json'

/**
 * La mensualidad de los planes se cobra en la moneda de PLANES_MONEDA (CRC en producción). Los textos de planes que no
 * reciben la moneda del backend tienen que ser neutros: nada de «mensualidad en dólares» fijo.
 */
const CLAVES = ['emprende.cupoTitle', 'emprende.cupoHint', 'emprende.cupoLlenoHint']
const DOLARES = /d[oó]lar|dollar|US\$|USD/i

function valor(arbol: unknown, ruta: string): unknown {
  return ruta.split('.').reduce<unknown>((n, k) => (n && typeof n === 'object' ? (n as Record<string, unknown>)[k] : undefined), arbol)
}

describe('textos de planes sin moneda fija', () => {
  it.each([['es', es], ['en', en], ['pt', pt]])('%s no dice que la mensualidad se cobra en dólares', (_idioma, arbol) => {
    for (const clave of CLAVES) {
      const texto = valor(arbol, clave)
      expect(typeof texto, clave).toBe('string')
      expect(texto as string, clave).not.toMatch(DOLARES)
    }
  })
})
