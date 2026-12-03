import { describe, it, expect, afterAll } from 'vitest'
import i18n from '@/i18n'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { claveCategoria, nombreCategoriaLocal } from './categoriaI18n'

const t = (clave: string, op: { defaultValue: string }) => i18n.t(clave, op)

describe('claveCategoria', () => {
  it('minúsculas, sin tildes y con guiones (como el slug de V151)', () => {
    expect(claveCategoria('Comidas y Bebidas')).toBe('comidas-y-bebidas')
    expect(claveCategoria('Decoración del Hogar')).toBe('decoracion-del-hogar')
    expect(claveCategoria('  Juguetes & Niños! ')).toBe('juguetes-ninos')
  })
})

describe('M5: categorías de plataforma traducidas', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it('EN y PT traducen "Comidas y Bebidas" y "Hogar"', async () => {
    await i18n.changeLanguage('en')
    expect(nombreCategoriaLocal('Comidas y Bebidas', t, 'en')).toBe('Food & Drinks')
    expect(nombreCategoriaLocal('Hogar', t, 'en')).toBe('Home')
    await i18n.changeLanguage('pt')
    expect(nombreCategoriaLocal('Comidas y Bebidas', t, 'pt')).toBe('Comidas e Bebidas')
    expect(nombreCategoriaLocal('Hogar', t, 'pt')).toBe('Casa')
  })

  it('una categoría creada por un negocio (sin traducción) se muestra tal cual', async () => {
    await i18n.changeLanguage('en')
    expect(nombreCategoriaLocal('Café de Tarrazú', t, 'en')).toBe('Café de Tarrazú')
  })

  it('en español respeta el nombre original, aunque cambie mayúsculas', () => {
    expect(nombreCategoriaLocal('HOGAR', t, 'es')).toBe('HOGAR')
    expect(nombreCategoriaLocal('Comidas y Bebidas', t, 'es-CR')).toBe('Comidas y Bebidas')
  })

  it('vacío o nulo → texto vacío', () => {
    expect(nombreCategoriaLocal(undefined, t, 'en')).toBe('')
    expect(nombreCategoriaLocal('  ', t, 'en')).toBe('')
  })

  it('cada clave de es coincide con su nombre en español; en y pt tienen texto propio', () => {
    const mapaEs = (es as { categoriasPlataforma: Record<string, string> }).categoriasPlataforma
    const mapaEn = (en as { categoriasPlataforma: Record<string, string> }).categoriasPlataforma
    const mapaPt = (pt as { categoriasPlataforma: Record<string, string> }).categoriasPlataforma
    for (const [clave, nombre] of Object.entries(mapaEs)) {
      expect(claveCategoria(nombre)).toBe(clave)
      expect(mapaEn[clave]).toBeTruthy()
      expect(mapaPt[clave]).toBeTruthy()
    }
    // Las 20 de V132 y las 6 del DataSeeder están cubiertas.
    expect(Object.keys(mapaEs).length).toBeGreaterThanOrEqual(26)
  })
})

describe('M5: "Buscar" en PT', () => {
  it('los textos del comprador dicen "Pesquisar"', async () => {
    await i18n.changeLanguage('pt')
    expect(i18n.t('common.search')).toBe('Pesquisar')
    expect(i18n.t('comprador.header.buscar')).toBe('Pesquisar')
    expect(i18n.t('comprador.nav.buscar')).toBe('Pesquisar')
    expect(i18n.t('search.placeholder')).toMatch(/^Pesquisar/)
    await i18n.changeLanguage('es')
  })
})
