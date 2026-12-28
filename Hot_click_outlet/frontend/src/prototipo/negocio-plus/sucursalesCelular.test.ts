import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const fuente = readFileSync(
  fileURLToPath(new URL('./SucursalesPage.tsx', import.meta.url)),
  'utf8',
)

describe('SucursalesPage en celular', () => {
  it('no queda texto menor a 12 px', () => {
    const tamanos = [...fuente.matchAll(/text-\[(\d+)px\]/g)].map((m) => Number(m[1]))
    expect(tamanos.length).toBeGreaterThan(0)
    expect(tamanos.every((px) => px >= 12)).toBe(true)
  })

  it('los textos de 10 y 11 px pasan a 12 px y md: no cambia', () => {
    expect(fuente).toContain('text-[12px] text-hc-muted md:text-xs')
    expect(fuente).toContain('text-[12px] text-hc-muted md:text-[13px]')
    expect(fuente).toContain('text-[12px] font-medium md:text-xs')
    expect(fuente).not.toMatch(/text-\[(9|10|11)px\]/)
  })

  it('el enlace Volver mide al menos 44 px en celular', () => {
    const enlace = fuente.match(/<Link to=\{rutaOpciones\} className="([^"]+)"/)
    expect(enlace).not.toBeNull()
    expect(enlace?.[1]).toContain('inline-flex min-h-11 items-center')
    expect(enlace?.[1]).toContain('md:hidden')
  })

  it('la ventana usa el foco común con foco inicial en el panel', () => {
    expect(fuente).toContain("import { useFocusTrap } from '@/hooks/useFocusTrap'")
    expect(fuente).toContain("useFocusTrap(panelRef, true, 'contenedor')")
    expect(fuente).toContain('tabIndex={-1}')
  })

  it('sin trampa de foco propia: Escape sí, Tab queda en el hook', () => {
    expect(fuente).toContain("e.key === 'Escape' && !enviando")
    expect(fuente).not.toContain('elementosFoco')
    expect(fuente).not.toMatch(/e\.key !== 'Tab'/)
    expect(fuente).not.toMatch(/\.shiftKey/)
  })
})
