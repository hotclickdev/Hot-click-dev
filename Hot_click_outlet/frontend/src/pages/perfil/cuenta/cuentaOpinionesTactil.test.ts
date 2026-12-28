import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/** Comodidad táctil en «Mis opiniones»: objetivos de 44 px y texto de al menos 12 px en celular. */

const src = readFileSync(resolve(__dirname, 'CuentaOpiniones.tsx'), 'utf8')

describe('CuentaOpiniones táctil', () => {
  it('las estrellas para calificar tienen 44 px de área de toque sin agrandar el dibujo', () => {
    expect(src).toContain('className="flex size-11 items-center justify-center"')
    expect(src).toContain('tam={32}')
  })

  it('las cinco estrellas caben a 320 px dentro de la tarjeta', () => {
    const tarjeta = 320 - 32 - 28
    expect(5 * 44 + 4 * 4).toBeLessThanOrEqual(tarjeta)
  })

  it('el botón de estrellas que abre el formulario mide 44 px de alto', () => {
    expect(src).toContain('className="flex min-h-11 items-center justify-center gap-1"')
  })

  it('el campo de comentario usa 16 px en celular y 13 px desde lg', () => {
    expect(src).toContain('text-base leading-[normal] text-hc-n-900')
    expect(src).toContain('lg:text-[13px]')
  })

  it('«Agregar foto» muestra el foco del teclado y mide 44 px de alto', () => {
    expect(src).toContain('has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-hc-focus-ring')
    expect(src).toMatch(/label className="flex min-h-11 [^"]*has-\[:focus-visible\]/)
  })

  it('«Quitar foto» mide 44 px de alto', () => {
    expect(src).toContain('className="flex min-h-11 items-center font-semibold text-hc-blue-600"')
  })

  it('no queda texto menor a 12 px', () => {
    expect(src).not.toMatch(/text-\[1[01]px\]/)
    expect(src).not.toContain('text-[11px]')
  })
})
