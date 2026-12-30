import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import FiltrosEstadoEncargo from '@/features/encargos/FiltrosEstadoEncargo'
import { etiquetaEstadoEncargo, FILTROS_ESTADO_ENCARGO } from './ventaLlegada'

/**
 * QA H-44: los filtros de Encargos del vendedor mostraban el estado crudo del sistema
 * («PENDIENTE_PAGO», con guion bajo y en mayúsculas). Ahora salen con texto legible en es, en y pt.
 */
const filtros = (lng: string, venta: boolean) =>
  renderToStaticMarkup(
    createElement(
      I18nextProvider,
      { i18n: i18n.cloneInstance({ lng }) },
      createElement(FiltrosEstadoEncargo, { filtro: 'PENDIENTE', onCambiar: () => {}, venta }),
    ),
  )

describe('Filtros de Encargos del vendedor con texto legible (H-44)', () => {
  it.each(['es', 'en', 'pt'])('%s: ningún filtro muestra el valor crudo del sistema (botones y chips)', (idioma) => {
    for (const venta of [false, true]) {
      const html = filtros(idioma, venta)
      for (const estado of FILTROS_ESTADO_ENCARGO) {
        expect(html, `${idioma} ${estado} venta=${venta}`).not.toContain(`>${estado}<`)
      }
      expect(html, `${idioma} venta=${venta}`).not.toMatch(/PENDIENTE_PAGO|encargosVendedor/)
    }
  })

  it('en español el filtro de estado «PENDIENTE_PAGO» dice «Esperando pago»', () => {
    for (const venta of [false, true]) {
      const html = filtros('es', venta)
      expect(html).toContain('>Esperando pago<')
      expect(html).toContain('>Por cotizar<')
      expect(html).toContain('>Todos<')
    }
  })

  it('en inglés y portugués salen traducidos', () => {
    expect(filtros('en', false)).toContain('>Awaiting payment<')
    expect(filtros('pt', false)).toContain('>Aguardando pagamento<')
  })
})

describe('etiquetaEstadoEncargo', () => {
  it.each(['es', 'en', 'pt'])('%s: todos los estados tienen texto legible', (idioma) => {
    const t = i18n.getFixedT(idioma)
    for (const estado of FILTROS_ESTADO_ENCARGO) {
      const texto = etiquetaEstadoEncargo(estado, t)
      expect(texto, `${idioma} ${estado}`).not.toMatch(/_|\{\{|encargosVendedor/)
      expect(texto, `${idioma} ${estado}`).not.toMatch(/^[A-Z]{3,}$/)
    }
  })

  it('sin traductor conserva los textos en español de siempre', () => {
    expect(etiquetaEstadoEncargo('PENDIENTE_PAGO')).toBe('Esperando pago')
    expect(etiquetaEstadoEncargo('PENDIENTE')).toBe('Por cotizar')
  })

  it('un estado nuevo que el cliente aún no conoce se muestra tal cual en vez de romper', () => {
    expect(etiquetaEstadoEncargo('EN_REVISION', i18n.getFixedT('es'))).toBe('EN_REVISION')
  })
})
