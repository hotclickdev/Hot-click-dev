import { afterEach, describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { POLITICAS_ACTUALIZADAS, fechaPoliticas } from './identidadComerciante'
import { textoPrecioProducto } from '@/utils/precioProducto'
import { textosVuelta } from '@/components/ui/returnVisitorTextos'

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

  it('H-82: el aviso «Bienvenido de vuelta» sigue el idioma', async () => {
    await i18n.changeLanguage('en')
    expect(textosVuelta(i18n.t, 0, true, 2)).toEqual({
      greeting: 'Welcome back!', detalle: 'You have 2 products in your order.', enlace: 'View order', cerrar: 'Close',
    })
    await i18n.changeLanguage('pt')
    const pt = textosVuelta(i18n.t, 5, false, 1)
    expect(pt.greeting).toBe('Você voltou depois de 5 dias!')
    expect(pt.detalle).toBe('Você tem 1 produto nos favoritos.')
    await i18n.changeLanguage('es')
    expect(textosVuelta(i18n.t, 1, true, 1).detalle).toBe('Tenés 1 producto en el pedido.')
  })
})
