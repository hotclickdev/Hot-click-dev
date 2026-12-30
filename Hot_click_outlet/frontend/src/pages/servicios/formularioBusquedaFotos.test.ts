import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const fuente = readFileSync(fileURLToPath(new URL('./FormularioBusqueda.tsx', import.meta.url)), 'utf8')

describe('fotos del formulario de búsqueda en celular', () => {
  it('«Quitar foto» tiene área de toque de 44 px sin agrandar el círculo visible', () => {
    expect(fuente).toContain('size-6 items-center justify-center rounded-full')
    expect(fuente).toContain('after:absolute after:inset-[-10px] after:content-[')
  })

  it('la fila de fotos baja de línea en pantallas angostas', () => {
    expect(fuente).toContain('flex flex-wrap items-center gap-[10px]')
  })

  it('la subida de foto se anuncia y el círculo es decorativo', () => {
    expect(fuente).toContain('role="status"')
    expect(fuente).toContain("t('cuenta.opiniones.subiendoFoto')")
    expect(fuente).toContain('aria-hidden="true"')
  })

  it('el círculo de subida no colapsa dentro de «status»', () => {
    expect(fuente).toContain('aria-hidden="true" className="block size-5 animate-spin rounded-full')
  })

  it('no queda texto menor a 12 px', () => {
    expect(fuente).not.toMatch(/text-\[(?:9|10|11)px\]/)
    expect(fuente).toContain('text-[12px] font-semibold leading-[normal]')
    expect(fuente).toContain('text-[12px] font-semibold text-hc-blue-600')
  })

  it('la fila de pasos también puede partirse en pantallas angostas', () => {
    expect(fuente).toContain('flex flex-wrap items-center gap-[6px]')
  })
})
