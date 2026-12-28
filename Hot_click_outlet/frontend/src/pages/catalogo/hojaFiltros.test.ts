import { readFileSync } from 'node:fs'
import path from 'node:path'
import { describe, expect, it } from 'vitest'

const raiz = path.resolve(__dirname, '../../..')
const hoja = readFileSync(path.join(raiz, 'src/pages/catalogo/HojaFiltros.tsx'), 'utf8')

describe('hoja de filtros del catálogo (Figma 26:888)', () => {
  it('mide con dvh para que la barra del celular no la tape', () => {
    expect(hoja).toContain('max-h-[92dvh]')
    expect(hoja).not.toContain('[92vh]')
  })

  it('el pie suma la zona segura del iPhone sin bajar de 24 px', () => {
    expect(hoja).toContain('pb-[max(24px,env(safe-area-inset-bottom,0px))]')
  })

  it('«Limpiar todo» tiene área de toque de al menos 44 px', () => {
    const lineaLimpiar = hoja.split('\n').find((linea) => linea.includes('onLimpiar') && linea.includes('className='))
    expect(lineaLimpiar).toBeDefined()
    expect(lineaLimpiar).toContain('min-h-[44px]')
    expect(lineaLimpiar).toContain('items-center')
  })
})
