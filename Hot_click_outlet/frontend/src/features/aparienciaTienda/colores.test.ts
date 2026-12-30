import { describe, expect, it } from 'vitest'
import { cumpleContraste } from '@/utils/contraste'
import { estiloMarcaTienda } from '@/pages/tienda/tiendaTheme'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import {
  CLAVES_COLOR, COLORES_POR_DEFECTO, PALETAS_SUGERIDAS, aplicarPaleta, coloresValidos, esHexValido, normalizarHex, paletaActiva, textoSobreColor,
} from './colores'

describe('hexadecimal #RRGGBB', () => {
  it('acepta #RRGGBB (con o sin #, en cualquier caja) y lo deja en mayúsculas', () => {
    expect(normalizarHex('#1e5a7a')).toBe('#1E5A7A')
    expect(normalizarHex('1E5A7A')).toBe('#1E5A7A')
    expect(normalizarHex('  #e73b33 ')).toBe('#E73B33')
  })

  it.each(['', '#', '#FFF', '#12345', '#1234567', '#GGGGGG', 'rojo', 'rgb(1,2,3)', '#12 456', '#1E5A7A;', '<b>'])('rechaza «%s»', (valor) => {
    expect(normalizarHex(valor)).toBeNull()
    expect(esHexValido(valor)).toBe(false)
  })
})

describe('contraste del texto sobre el color (WCAG AA)', () => {
  it('el blanco se mantiene cuando se lee, y si no se cambia a un texto oscuro que sí cumple 4,5:1', () => {
    const oscuro = textoSobreColor('#1F2937')!
    expect(oscuro).toMatchObject({ texto: '#FFFFFF', ajustado: false })
    const claro = textoSobreColor('#FFE08A')!
    expect(claro.ajustado).toBe(true)
    for (const c of ['#1F2937', '#FFE08A', '#7FD1FF', '#808080', '#000000', '#FFFFFF', '#E73B33']) {
      const r = textoSobreColor(c)!
      expect(cumpleContraste(r.texto, [c]), c).toBe(true)
      expect(r.razon).toBeGreaterThanOrEqual(4.5)
    }
  })

  it('un color inválido no tiene aviso', () => {
    expect(textoSobreColor('#12')).toBeNull()
  })
})

describe('paletas sugeridas', () => {
  it('hay entre 8 y 12, con id único; la primera es la de siempre', () => {
    expect(PALETAS_SUGERIDAS.length).toBeGreaterThanOrEqual(8)
    expect(PALETAS_SUGERIDAS.length).toBeLessThanOrEqual(12)
    expect(new Set(PALETAS_SUGERIDAS.map((p) => p.id)).size).toBe(PALETAS_SUGERIDAS.length)
    expect(aplicarPaleta(PALETAS_SUGERIDAS[0])).toEqual(COLORES_POR_DEFECTO)
  })

  it('todos los colores son #RRGGBB válidos y su texto se lee en la tienda (4,5:1)', () => {
    for (const p of PALETAS_SUGERIDAS) {
      const v = estiloMarcaTienda(p) as Record<string, string>
      for (const k of CLAVES_COLOR) expect(esHexValido(p[k]), `${p.id} ${k}`).toBe(true)
      for (const t of ['--t-primary', '--t-secondary', '--t-accent']) expect(cumpleContraste(v[`${t}-texto`], [v[t]]), `${p.id} ${t}`).toBe(true)
    }
  })

  it('son sobrias: ninguna es muy saturada, salvo la de HotClick', () => {
    const saturacion = (hex: string) => {
      const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
      const max = Math.max(r, g, b)
      const min = Math.min(r, g, b)
      const l = (max + min) / 2
      return max === min ? 0 : (max - min) / (1 - Math.abs(2 * l - 1)) // saturación HSL
    }
    for (const p of PALETAS_SUGERIDAS.filter((x) => x.id !== 'hotclick')) {
      for (const k of CLAVES_COLOR) expect(saturacion(p[k]), `${p.id} ${k}`).toBeLessThan(0.65)
    }
  })

  it('cada paleta tiene nombre en es, en y pt', () => {
    for (const idioma of [es, en, pt]) {
      const nombres = idioma.aparienciaTienda.colores.paletas as Record<string, string>
      for (const p of PALETAS_SUGERIDAS) expect(nombres[p.id]?.trim(), p.id).toBeTruthy()
    }
  })

  it('aplicar una paleta cambia los tres colores y se reconoce como activa; unos colores propios no', () => {
    const grafito = PALETAS_SUGERIDAS.find((p) => p.id === 'grafito')!
    const aplicado = aplicarPaleta(grafito)
    expect(aplicado).toEqual({ colorPrimario: grafito.colorPrimario, colorSecundario: grafito.colorSecundario, colorAcento: grafito.colorAcento })
    expect(paletaActiva(aplicado)).toBe('grafito')
    expect(paletaActiva({ ...aplicado, colorAcento: '#123456' })).toBeNull()
  })
})

describe('colores del borrador', () => {
  const base = COLORES_POR_DEFECTO
  it('un hex a medias no pisa el color guardado; uno completo sí, normalizado', () => {
    expect(coloresValidos({ ...base, colorPrimario: '#1E5' }, base).colorPrimario).toBe(base.colorPrimario)
    expect(coloresValidos({ ...base, colorPrimario: '#1e5a7a' }, base).colorPrimario).toBe('#1E5A7A')
  })
})
