import { describe, expect, it } from 'vitest'
import { cumpleContraste } from '@/utils/contraste'
import en from '@/i18n/locales/en.json'
import es from '@/i18n/locales/es.json'
import pt from '@/i18n/locales/pt.json'
import { IDENTIDAD_POR_DEFECTO, identidadDe, TODAS_LAS_IDENTIDADES } from './categoriaIdentidad'

/** n/0 y n/50 de cada tema (src/index.css): los fondos donde se pinta el acento. */
const FONDOS = { claro: ['#FFFFFF', '#F8F9FB'], oscuro: ['#14171C', '#050608'] }

const frases = (locale: { categoriaPagina: { frases: Record<string, string> } }) => locale.categoriaPagina.frases

describe('identidad de las categorías', () => {
  it.each(TODAS_LAS_IDENTIDADES.map((i) => [i.frase, i] as const))('%s: el acento cumple AA en claro y oscuro', (_frase, { acento }) => {
    expect(cumpleContraste(acento.claro, FONDOS.claro)).toBe(true)
    expect(cumpleContraste(acento.oscuro, FONDOS.oscuro)).toBe(true)
  })

  it('cada frase existe en es, en y pt, y ninguna sobra', () => {
    const usadas = TODAS_LAS_IDENTIDADES.map((i) => i.frase.replace('categoriaPagina.frases.', '')).sort()
    for (const locale of [es, en, pt]) {
      expect(Object.keys(frases(locale)).sort()).toEqual(usadas)
      expect(Object.values(frases(locale)).every((f) => f.trim().length > 0)).toBe(true)
    }
  })

  it('una categoría fuera del mapa usa los valores por defecto', () => {
    expect(identidadDe('velas-de-dona-ana')).toBe(IDENTIDAD_POR_DEFECTO)
    expect(identidadDe('constructor')).toBe(IDENTIDAD_POR_DEFECTO)
    expect(identidadDe('mascotas')).not.toBe(IDENTIDAD_POR_DEFECTO)
  })
})
