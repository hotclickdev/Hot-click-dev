import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

const SRC = join(process.cwd(), 'src')
const fuente = readFileSync(join(SRC, 'components/ui/SearchPanel.tsx'), 'utf8')
// El foco al abrir y el Escape viven en useSearchPanel (otra rama los edita): solo se verifica que se conserven.
const panelHook = readFileSync(join(SRC, 'components/ui/searchPanel/useSearchPanel.ts'), 'utf8')

// Bloques completos de elemento (soporta JSX multilínea), como en buscadorAria.wiring.test.ts.
const bloquesBoton = fuente.match(/<button\b[\s\S]*?<\/button>/g) ?? []
const bloquesInput = fuente.match(/<input\b[\s\S]*?\/>/g) ?? []
const clasesEn = (marca: string) =>
  [...bloquesBoton, ...bloquesInput].find((b) => b.includes(marca))?.match(/className="([^"]+)"/)?.[1] ?? ''

describe('buscador táctil: botones de 44 px y campo sin acercar la pantalla en iPhone', () => {
  it('el botón de volver mide 44x44 px (icono 22 px + padding 11 px) con margen negativo que no agranda la barra', () => {
    const clases = clasesEn("t('search.back')")
    expect(clases).toContain('p-[11px]')
    expect(clases).toContain('-m-[11px]')
    expect(clases).not.toContain('-m-1 p-1')
  })

  it('el botón de limpiar mide 44x44 px (icono 18 px + padding 13 px) sin agrandar la fila', () => {
    const clases = clasesEn("t('search.clearSearch')")
    expect(clases).toContain('p-[13px]')
    expect(clases).toContain('-m-[13px]')
    expect(clases).toContain('shrink-0')
  })

  it('el campo usa 16 px en celular (evita el zoom de iOS) y 15 px desde md', () => {
    const clases = clasesEn('hc-input-libre')
    expect(clases).toContain('text-[16px]')
    expect(clases).toContain('md:text-[15px]')
    expect(clases).not.toMatch(/(?<!md:)text-\[15px\]/)
  })

  it('el campo no desborda a 320 px: flex-1 con min-w-0 y los iconos con shrink-0', () => {
    expect(clasesEn('hc-input-libre')).toContain('min-w-0 flex-1')
    expect(fuente).toMatch(/loading && <span className="size-4 shrink-0/)
  })

  it('conserva el foco al abrir, Escape, los aria-label y el comportamiento de limpiar', () => {
    expect(fuente).toContain('ref={panel.inputRef}')
    expect(fuente).toContain('useFocusTrap(dialogoRef')
    expect(fuente).toContain("t('search.back')")
    expect(fuente).toContain("t('search.inputLabel')")
    expect(fuente).toContain("t('search.clearSearch')")
    expect(fuente).toContain("t('search.placeholder')")
    expect(fuente).toContain("onClick={() => panel.setQuery('')}")
    expect(fuente).toContain("e.key === 'Enter'")
    expect(panelHook).toContain("e.key === 'Escape'")
    expect(panelHook).toContain('inputRef.current?.focus')
    expect(fuente).toContain('useSearchPanel')
  })

  it('sin claves de i18n nuevas en el panel', () => {
    expect(fuente).not.toMatch(/t\('search\.(?!dialogLabel|back|inputLabel|placeholder|clearSearch)/)
  })
})
