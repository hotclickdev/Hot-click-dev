import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

/**
 * Contraste del panel del vendedor (P?: el rojo de marca sobre blanco daba 4,14 y
 * el verde de éxito sobre su fondo 3,97, por debajo de AA). Los textos usan los
 * tokens `text-hc-primary-text` y `text-hc-success-text`; íconos, bordes, fondos
 * y botones quedan igual.
 */
const ARCHIVOS = [
  'compartido/ui.tsx',
  'compartido/ReportesPage.tsx',
  'emprendedor/pages/ReportesPage.tsx',
  'emprendedor/pages/DetalleProductoPage.tsx',
  'emprendedor/ui/BadgeEstado.tsx',
  'emprendedor/ui/FilaOpcion.tsx',
  'admin/AdminUi.tsx',
]

/** Clase exacta: no confunde text-hc-primary con text-hc-primary-text ni text-hc-success con text-hc-success-text. */
const CLASE_BAJA = /(?<![\w:-])text-hc-(primary|success)(?![\w-])/

describe('panel del vendedor: rojo y verde de texto pasan AA (4.5:1)', () => {
  it('ninguno de los siete archivos colorea texto con text-hc-primary ni text-hc-success', () => {
    const malos: string[] = []
    for (const archivo of ARCHIVOS) {
      const lineas = readFileSync(new URL(archivo, import.meta.url), 'utf8').split('\n')
      lineas.forEach((linea, i) => {
        if (CLASE_BAJA.test(linea)) malos.push(`${archivo}:${i + 1}`)
      })
    }
    expect(malos).toEqual([])
  })

  it('los siete archivos usan los tokens de texto con AA', () => {
    for (const archivo of ARCHIVOS) {
      const contenido = readFileSync(new URL(archivo, import.meta.url), 'utf8')
      expect(contenido, archivo).toMatch(/(?<![\w-])text-hc-(primary|success)-text(?![\w-])/)
    }
  })
})

function luminancia(hex: string): number {
  const canal = (i: number) => {
    const c = Number.parseInt(hex.slice(i, i + 2), 16) / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  }
  return 0.2126 * canal(1) + 0.7152 * canal(3) + 0.0722 * canal(5)
}

function contraste(a: string, b: string): number {
  const [claro, oscuro] = [luminancia(a), luminancia(b)].sort((x, y) => y - x)
  return (claro + 0.05) / (oscuro + 0.05)
}

describe('pares texto y fondo del panel (tema claro y oscuro)', () => {
  it('cada texto llega a 4.5:1 sobre su fondo', () => {
    expect(contraste('#D02A23', '#FFFFFF')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#D02A23', '#FEF2F1')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#F0524A', '#0C0E12')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#F0524A', '#3A1513')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#107142', '#FFFFFF')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#107142', '#E9F7F0')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#3DCB82', '#0C0E12')).toBeGreaterThanOrEqual(4.5)
    expect(contraste('#3DCB82', '#10301F')).toBeGreaterThanOrEqual(4.5)
  })
})
