import { describe, expect, it, vi } from 'vitest'
import { createElement, type ComponentProps, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import ResumenCarrito, { BotonContinuarResumen } from './ResumenCarrito'

// El resumen enlaza a la política de devoluciones: necesita router.
const pintar = (props: ComponentProps<typeof ResumenCarrito>) =>
  renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ResumenCarrito, props)))

const pintarResumen = (escritorio: boolean) =>
  pintar({
    paquetes: [],
    unidades: 2,
    subtotal: 1000,
    envio: 0,
    total: 1000,
    escritorio,
    onContinuar: () => {},
  })

describe('H-86: carrito móvil siempre con «Continuar compra»', () => {
  it('el resumen móvil trae su propio botón «Continuar compra» (el pie fijo se oculta mientras se ve)', () => {
    const html = pintarResumen(false)
    const texto = i18n.t('cart.continuar')
    expect(texto).not.toBe('cart.continuar')
    expect(html).toMatch(new RegExp(`<button[^>]*data-continuar-resumen[^>]*>${texto}</button>`))
  })

  it('el botón del resumen llama a onContinuar', () => {
    const onContinuar = vi.fn()
    const boton = BotonContinuarResumen({ texto: 'Continuar compra', onContinuar }) as ReactElement<{ onClick: () => void }>
    boton.props.onClick()
    expect(onContinuar).toHaveBeenCalledTimes(1)
  })

  it('con envío "Varía" el carrito avisa que se suma al elegir la entrega (QA C-016)', () => {
    const props = { paquetes: [], unidades: 1, subtotal: 1000, envio: 0, total: 1000, onContinuar: () => {}, envioVaria: true }
    const aviso = i18n.t('cart.envioSeCalcula')
    expect(aviso).not.toBe('cart.envioSeCalcula')
    for (const escritorio of [true, false]) {
      expect(pintar({ ...props, escritorio, avisoEnvioAlElegir: true })).toContain(aviso)
      // En el checkout "Varía" es la encomienda: no lleva este aviso.
      expect(pintar({ ...props, escritorio })).not.toContain(aviso)
    }
  })

  it('escritorio sigue con un solo botón principal (sin duplicar)', () => {
    const html = pintarResumen(true)
    expect(html).not.toContain('data-continuar-resumen')
    expect(html.match(/Continuar compra/g)?.length ?? 0).toBe(1)
  })
})
