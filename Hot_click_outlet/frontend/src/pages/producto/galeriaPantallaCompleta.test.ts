// @vitest-environment jsdom
import { act, createElement } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import ProductGalleryFullscreen from './ProductGalleryFullscreen'
import { compartirProducto } from './compartirProducto'

vi.mock('./compartirProducto', () => ({ compartirProducto: vi.fn(async () => 'copiado') }))

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

const GALERIA = ['foto-1.jpg', 'foto-2.jpg', 'foto-3.jpg']

type Props = Parameters<typeof ProductGalleryFullscreen>[0]

let root: Root

function montar(props: Partial<Props> = {}) {
  const propsFinales = {
    open: true, onClose: vi.fn(), galeria: GALERIA, activeImg: 0, onSelectImg: vi.fn(),
    titulo: 'Mesa de cedro', precioLabel: '₡45 000', ...props,
  }
  act(() => { root.render(createElement(ProductGalleryFullscreen, propsFinales)) })
  return propsFinales
}

const dialogo = () => document.querySelector('[role="dialog"]') as HTMLElement
const boton = (etiqueta: string) => dialogo().querySelector(`button[aria-label="${etiqueta}"]`) as HTMLButtonElement
const tabular = (haciaAtras = false) =>
  document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: haciaAtras, cancelable: true }))
const escapar = () => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }))

beforeEach(async () => {
  await i18n.changeLanguage('es')
  // jsdom no calcula layout: un rect ficticio hace visibles los controles para el trampa de foco.
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList)
  const contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  root = createRoot(contenedor)
})

afterEach(() => {
  act(() => { root.unmount() })
  vi.restoreAllMocks()
  document.body.innerHTML = ''
})

describe('galería a pantalla completa accesible', () => {
  it('cerrar y compartir se tocan en al menos 44×44 px (compartir sin reducir su área extendida)', () => {
    montar()
    // En Tailwind cada paso de espaciado vale 4 px (0.5 vale 2 px).
    const px = (paso: string) => Number(paso) * 4
    const tactil = (clases: string) =>
      px(clases.match(/\bsize-([\d.]+)\b/)?.[1] ?? '0') + 2 * px(clases.match(/after:-inset-([\d.]+)/)?.[1] ?? '0')
    const clases = (el: HTMLElement) => el.getAttribute('class') ?? ''
    expect(tactil(clases(boton('Cerrar galería')))).toBeGreaterThanOrEqual(44)
    const compartir = clases(boton('Compartir'))
    expect(tactil(compartir)).toBeGreaterThanOrEqual(44)
    expect(compartir).toContain('after:-inset-3')
  })

  it('el contador de fotos anuncia los cambios en una región aria-live', () => {
    montar({ activeImg: 0 })
    const vivo = () => dialogo().querySelector('[aria-live="polite"]') as HTMLElement
    expect(vivo().getAttribute('aria-atomic')).toBe('true')
    expect(vivo().textContent).toBe('1 / 3')
    montar({ activeImg: 2 })
    expect(vivo().textContent).toBe('3 / 3')
  })

  it('al compartir, el aviso sale del botón: vive en un role="status" y a 12 px', async () => {
    montar()
    const status = dialogo().querySelector('[role="status"]') as HTMLElement
    expect(status.textContent).toBe('')
    await act(async () => { boton('Compartir').click() })
    const aviso = status.querySelector('span') as HTMLElement
    expect(status.textContent).toBe(i18n.t('product.enlaceCopiado'))
    expect(boton('Compartir').contains(aviso)).toBe(false)
    expect(aviso.className).toContain('text-[12px]')
    expect(aviso.className).not.toContain('text-[11px]')
    expect(compartirProducto).toHaveBeenCalledWith('Mesa de cedro')
  })

  it('Tab queda atrapado en el diálogo y Escape lo cierra desde el componente (no desde useFocusTrap)', () => {
    const props = montar()
    const cerrar = boton('Cerrar galería')
    const ultimaMiniatura = dialogo().querySelectorAll('button')[4] as HTMLButtonElement
    // Al abrir el foco entra al primer control del diálogo.
    expect(document.activeElement).toBe(cerrar)
    // En el último control Tab da la vuelta al primero, y en el primero Mayús+Tab a la última.
    ultimaMiniatura.focus()
    tabular()
    expect(document.activeElement).toBe(cerrar)
    tabular(true)
    expect(document.activeElement).toBe(ultimaMiniatura)
    // Escape lo maneja el diálogo (ProductGalleryFullscreen), no el trampa de foco.
    escapar()
    expect(props.onClose).toHaveBeenCalledTimes(1)
  })
})
