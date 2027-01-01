import { afterEach, describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { POLITICAS_ACTUALIZADAS, fechaPoliticas } from './identidadComerciante'
import { textoPrecioProducto } from '@/utils/precioProducto'

/** H-85/H-88: marco legal y «A cotizar» siguen el idioma elegido; el cuerpo legal queda en español. */
describe('textos del comprador en en/pt', () => {
  afterEach(async () => { await i18n.changeLanguage('es') })

  it('la fecha de las políticas sale en el idioma de la interfaz', () => {
    expect(fechaPoliticas('es')).toBe(POLITICAS_ACTUALIZADAS)
    expect(fechaPoliticas('en')).toMatch(/December/)
    expect(fechaPoliticas('pt')).toMatch(/dezembro/)
  })

  it('el aviso de versión vinculante existe en en y pt', () => {
    expect(i18n.t('comprador.legal.avisoIdioma', { lng: 'en' })).toMatch(/Spanish version is the legally binding/)
    expect(i18n.t('comprador.legal.avisoIdioma', { lng: 'pt' })).toMatch(/juridicamente vinculante/)
  })

  it('«A cotizar» se traduce en las tarjetas', async () => {
    const cotizable = { esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION', precio: 1 }
    expect(textoPrecioProducto(cotizable)).toBe('A cotizar')
    await i18n.changeLanguage('en')
    expect(textoPrecioProducto(cotizable)).toBe('Price on request')
    await i18n.changeLanguage('pt')
    expect(textoPrecioProducto(cotizable)).toBe('Sob orçamento')
  })
})
