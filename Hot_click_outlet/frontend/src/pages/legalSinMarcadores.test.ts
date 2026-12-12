import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * H-87: las páginas legales públicas no deben mostrar marcadores internos
 * de trabajo. Se quitan los comentarios de código antes de buscar, porque
 * ahí sí se permiten notas internas.
 */
const ARCHIVOS = [
  'components/comprador/PaginaLegal.tsx',
  'pages/devoluciones/devolucionesData.tsx',
  'pages/TerminosPage.tsx',
  'pages/envios/enviosData.ts',
]

const MARCADORES = ['[REVISIÓN LEGAL]', '[PENDIENTE]']

function textoSinComentarios(rel: string): string {
  const fuente = readFileSync(resolve(__dirname, '..', rel), 'utf8')
  return fuente
    .replace(/\{\/\*[\s\S]*?\*\/\}/g, '')
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/^\s*\/\/.*$/gm, '')
}

describe('páginas legales sin marcadores internos', () => {
  it.each(ARCHIVOS)('%s no muestra marcadores al usuario', (rel) => {
    const texto = textoSinComentarios(rel)
    for (const marcador of MARCADORES) {
      expect(texto.includes(marcador), `${rel} muestra ${marcador}`).toBe(false)
    }
  })
})
