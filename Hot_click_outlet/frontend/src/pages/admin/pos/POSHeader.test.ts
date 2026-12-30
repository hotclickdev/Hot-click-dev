import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import POSHeader from './POSHeader'

vi.mock('@/store/authStore', () => {
  const estado = { empresaNombre: 'Demo', userName: 'Ana', userRole: 'EMPRENDEDOR' }
  const hook = (sel: (s: typeof estado) => unknown) => sel(estado)
  hook.getState = () => estado
  return { default: hook }
})

const pintar = (props: Record<string, unknown> = {}) =>
  renderToStaticMarkup(createElement(MemoryRouter, { initialEntries: ['/emprendedor/pos'] },
    createElement(ToastProvider, null, createElement(POSHeader, { turno: null, step: 'venta', ...props }))))

describe('encabezado del POS en el celular', () => {
  it('el enlace «Historial» siempre es visible, también en pantalla angosta', async () => {
    await i18n.changeLanguage('es')
    const html = pintar({ turno: { id: 1 } })
    const enlace = html.match(/<a[^>]*>Historial<\/a>/)?.[0] ?? ''
    expect(enlace).toContain('href="/emprendedor/pos/historial"')
    expect(enlace).not.toContain('hidden')
    expect(enlace).not.toContain('sm:block')
  })

  it('las acciones del encabezado tienen al menos 44 px de alto para el dedo', async () => {
    await i18n.changeLanguage('es')
    const html = pintar({ turno: { id: 1 }, onCerrarTurno: () => undefined, mostrarVolverSistema: true })
    // Tema, volver, cerrar turno, historial, retiro y reportar.
    expect(html.match(/min-h-11/g)?.length).toBe(6)
  })

  it('el botón de solo icono (tema) ocupa 44 px en ambas dimensiones', () => {
    const html = pintar()
    expect(html).toContain('min-h-11 min-w-11')
  })

  it('la fila permite pasar a dos líneas y no encierra acciones en un ancho fijo', async () => {
    await i18n.changeLanguage('es')
    const html = pintar({ turno: { id: 1 } })
    expect(html).toContain('flex-wrap')
    expect(html).not.toMatch(/overflow-x-auto|whitespace-nowrap/)
  })

  it('sin flechas de texto ni emojis en el encabezado', async () => {
    await i18n.changeLanguage('es')
    const html = pintar({ turno: { id: 1 }, onCerrarTurno: () => undefined, mostrarVolverSistema: true })
    expect(html).not.toContain('←')
    expect(html).not.toMatch(/[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/u)
  })
})
