import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const leer = (rel: string) => readFileSync(fileURLToPath(new URL(rel, import.meta.url)), 'utf8')
const ARCHIVOS = ['./EquipoPage.tsx', './EquipoInvitaciones.tsx']

// Riesgo 28-dic: en 320 px la etiqueta de estado (antes 10 px) era ilegible y podía empujar los botones fuera de la fila.
describe('Etiquetas de estado del equipo legibles en celular', () => {
  it.each(ARCHIVOS)('%s: la etiqueta de estado mide 12 px y no repite md:text-xs', (rel) => {
    const src = leer(rel)
    expect(src).not.toMatch(/text-\[(?:9|10|11)px\]/)
    expect(src).not.toContain('md:text-xs')
    expect(src).toMatch(/py-1 text-xs font-semibold/)
  })

  it.each(ARCHIVOS)('%s: la fila baja de línea (flex-wrap) y no recorta la etiqueta', (rel) => {
    const src = leer(rel)
    expect(src).toContain('flex-wrap')
    expect(src).toContain('shrink-0 rounded-md')
  })

  it.each(ARCHIVOS)('%s: los botones conservan 44 px (min-h-11)', (rel) => {
    const botones = leer(rel).match(/min-h-11 shrink-0 px-2 text-xs font-semibold/g) ?? []
    expect(botones.length).toBeGreaterThanOrEqual(2)
  })
})
