import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const leer = (rel: string) => readFileSync(join(process.cwd(), 'src', rel), 'utf8')

const detalle = leer(join('features', 'encargos', 'EncargoDetalle.tsx'))
const panel = leer(join('features', 'encargos', 'EncargosPanel.tsx'))
const trampa = leer(join('hooks', 'useFocusTrap.ts'))

describe('EncargoDetalle: ventana accesible', () => {
  it('la capa del detalle se anuncia como ventana con aria-modal y título etiquetado', () => {
    expect(detalle).toContain('role="dialog"')
    expect(detalle).toContain('aria-modal="true"')
    expect(detalle).toMatch(/aria-labelledby=\{tituloId\}/)
    expect(detalle).toMatch(/<h2 id=\{tituloId\}/)
    expect(detalle).toMatch(/useId\(\)/)
  })

  it('usa useFocusTrap tal cual para mantener el foco dentro y devolverlo al cerrar', () => {
    expect(detalle).toContain("from '@/hooks/useFocusTrap'")
    expect(detalle).toMatch(/useFocusTrap\(dialogRef, true\)/)
    expect(trampa).toContain('destinoTab')
    expect(trampa).toContain('previoActivo?.isConnected')
  })

  it('Escape cierra, salvo mientras se guarda (busy)', () => {
    expect(detalle).toMatch(/e\.key === 'Escape' && !busy/)
  })
})

describe('EncargoDetalle: botones cómodos', () => {
  it('Cerrar mide al menos 44 px de alto', () => {
    expect(detalle).toMatch(/className="text-sm min-h-\[44px\]">Cerrar<\/button>/)
  })

  it('Sí y Cancelar miden al menos 44 px de alto', () => {
    expect(detalle).toContain("text-xs min-h-[44px] px-4 py-2 rounded-full font-semibold text-white")
    expect(detalle).toContain("text-xs min-h-[44px] px-4 py-2 rounded-full border")
  })

  it('los botones de estado de producción miden al menos 44 px de alto', () => {
    expect(detalle).toContain("text-xs min-h-[44px] px-3 py-1.5 rounded-full border")
  })

  it('la ventana usa unidades dinámicas en celular (90dvh)', () => {
    expect(detalle).toContain('max-h-[90dvh]')
    expect(detalle).not.toContain('max-h-[90vh]')
  })
})

describe('EncargosPanel: sin texto menor a 12 px', () => {
  it('los textos de 10 y 11 px pasan a 12 px', () => {
    expect(panel).not.toMatch(/text-\[(10|11)px\]/)
    expect(panel.match(/text-\[12px\]/g) ?? []).toHaveLength(4)
  })
})
