import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import type { ObligacionNegocio } from '@/services/facturaPedidoService'
import { Fila } from './FacturaPedidosPanel'

const base = {
  id: 7, numeroPedido: 'P-7', estado: 'VENCIDA_RECARGO_POR_PAGAR', solicitadaEn: '2026-12-01', fechaLimite: '2026-12-16',
  diasRestantes: 0, puedeSubirXml: false, tieneXml: false,
} as unknown as ObligacionNegocio

async function html(o: Partial<ObligacionNegocio>, lng = 'es'): Promise<string> {
  await i18n.changeLanguage(lng)
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(Fila, { o: { ...base, ...o } as ObligacionNegocio, onSubido: () => {} })))
}

describe('FacturaPedidosPanel: recargo vencido', () => {
  it('equipo (sin recargoCrc): no muestra ₡0 ni el aviso del enlace, dice que lo ve el propietario', async () => {
    const h = await html({ recargoCrc: null })
    expect(h).toContain('El propietario ve el monto del recargo')
    expect(h).not.toContain('₡0')
    expect(h).not.toContain('Estamos generando tu enlace')
  })

  it('texto traducido en en y pt', async () => {
    expect(await html({ recargoCrc: null }, 'en')).toContain('The owner sees the surcharge')
    expect(await html({ recargoCrc: null }, 'pt')).toContain('O proprietário vê')
    await i18n.changeLanguage('es')
  })

  it('dueño: ve el monto y el enlace de pago', async () => {
    const h = await html({ recargoCrc: 6500, enlaceUrl: 'https://pago.example/x', enlaceMontoCrc: 6500 })
    expect(h).toContain('El recargo es de')
    expect(h).toContain('href="https://pago.example/x"')
  })

  it('dueño sin enlace aún: sigue el aviso de generación', async () => {
    expect(await html({ recargoCrc: 6500 })).toContain('Estamos generando tu enlace')
  })
})
