import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const aqui = dirname(fileURLToPath(import.meta.url))
const leer = (rel: string) => readFileSync(resolve(aqui, rel), 'utf8')

describe('ParentCategoryRow: legible en celular', () => {
  const fila = leer('ParentCategoryRow.tsx')

  it('no deja textos de 11 px (contador y nombres de hijos)', () => {
    expect(fila).not.toContain('text-[11px]')
  })

  it('«Ver más» llega a 44 px de alto con inline-flex', () => {
    expect(fila).toMatch(/inline-flex min-h-11 shrink-0 items-center/)
  })

  it('con nombre largo el botón no se sale: el título se recorta', () => {
    expect(fila).toContain('min-w-0')
    expect(fila).toContain('truncate')
    expect(fila).toContain('shrink-0')
  })

  it('une «Ver más» al nombre de su categoría con aria-labelledby', () => {
    expect(fila).toContain('useId')
    expect(fila).toMatch(/aria-labelledby=\{`\$\{tituloId\} \$\{verMasId\}`\}/)
    expect(fila).toMatch(/id=\{tituloId\}/)
    expect(fila).toMatch(/id=\{verMasId\}/)
  })
})

describe('MasDeLaMarca: legible en celular', () => {
  const comp = leer('../producto/MasDeLaMarca.tsx')

  it('no deja textos de 11 px; las iniciales decorativas quedan en 10 px', () => {
    expect(comp).not.toContain('text-[11px]')
    expect(comp).toContain('text-[10px]')
  })

  it('«Ver todos» llega a 44 px de alto', () => {
    expect(comp).toMatch(/min-h-11/)
  })
})
