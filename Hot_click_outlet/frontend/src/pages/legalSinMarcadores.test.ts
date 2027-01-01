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
  'pages/PrivacidadPage.tsx',
  'pages/envios/enviosData.ts',
]

const MARCADORES = ['[REVISIÓN LEGAL]', '[PENDIENTE]', '[PROGRAMAR', '[confirmar', '[validar', '[ver vacío', 'NOTA INTERNA', 'BORRADOR']

/** El repositorio es público: la cédula del titular llega del servidor, nunca escrita en el código. */
const CEDULA_FISICA = /\b\d-\d{4}-\d{4}\b/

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

  it.each([...ARCHIVOS, 'legal/identidadComerciante.ts', 'legal/BloqueIdentidad.tsx'])('%s no trae una cédula escrita', (rel) => {
    expect(readFileSync(resolve(__dirname, '..', rel), 'utf8')).not.toMatch(CEDULA_FISICA)
  })
})
