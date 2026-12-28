// @vitest-environment jsdom
import { createElement } from 'react'
import type { AxiosResponse } from 'axios'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '@/components/ui/Toast'
import { sucursalService } from '@/services/sucursalService'
import { PLAN_NEGOCIO_PLUS } from '../compartido/plan'
import { SellerPlanProvider } from '../compartido/SellerPlanContext'
import SucursalesPage from './SucursalesPage'

vi.mock('@/services/sucursalService', () => ({
  sucursalService: {
    getAll: vi.fn(() => Promise.resolve({ data: [] })),
    create: vi.fn(() =>
      Promise.resolve({ data: { id: 9, nombre: 'Norte', ubicacion: 'Heredia', activo: true, ventasMes: 0 } })),
    renombrar: vi.fn(),
    desactivar: vi.fn(() => Promise.resolve({ data: {} })),
  },
}))

/** En jsdom no hay layout: matchMedia (framer-motion) y getClientRects (foco atrapado) se simulan. */
beforeAll(() => {
  Object.defineProperty(window, 'ResizeObserver', {
    writable: true,
    value: class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  })
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (consulta: string) => ({
      matches: consulta.includes('prefers-reduced-motion: reduce'),
      media: consulta,
      onchange: null,
      addListener: () => {},
      removeListener: () => {},
      addEventListener: () => {},
      removeEventListener: () => {},
      dispatchEvent: () => false,
    }),
  })
  HTMLElement.prototype.getClientRects = function getClientRects() {
    return [{ width: 10, height: 10 }] as unknown as DOMRectList
  }
  Element.prototype.scrollIntoView = () => {}
})

afterAll(() => {
  // @ts-expect-error stub de prueba
  delete HTMLElement.prototype.getClientRects
})

function montar() {
  return render(
    createElement(MemoryRouter, null,
      createElement(SellerPlanProvider, {
        plan: PLAN_NEGOCIO_PLUS,
        children: createElement(ToastProvider, null, createElement(SucursalesPage)),
      })),
  )
}

async function abrirCrear(user: ReturnType<typeof userEvent.setup>) {
  await user.click(screen.getAllByRole('button', { name: '+ Agregar sucursal' })[0])
  const dialogo = await screen.findByRole('dialog', { name: 'Agregar sucursal' })
  // La transición de entrada del paso bloquea Continuar (bloqueado) mientras dura.
  await new Promise((r) => setTimeout(r, 800))
  return dialogo
}

async function avanzar(
  user: ReturnType<typeof userEvent.setup>,
  dialogo: HTMLElement,
  pasoDestino: string,
) {
  await user.click(within(dialogo).getByRole('button', { name: 'Continuar' }))
  await within(dialogo).findByText(pasoDestino, undefined, { timeout: 3000 })
  // La entrada del nuevo paso bloquea el siguiente Continuar mientras dura la transición.
  await new Promise((r) => setTimeout(r, 800))
}

function rechazarTextosMenoresA12Px(raiz: HTMLElement) {
  for (const el of raiz.querySelectorAll<HTMLElement>('*')) {
    expect(el.className).not.toMatch(/text-\[(9|10|11)px\]/)
  }
}

describe('SucursalesPage en celular', () => {
  afterEach(cleanup)

  it('el enlace Volver queda en el DOM con 44 px de alto en celular', () => {
    montar()
    const volver = screen.getByRole('link', { name: '← Volver' })
    expect(volver.getAttribute('href')).toBe('/negocio-plus/opciones')
    expect(volver.className).toContain('min-h-11')
    expect(volver.className).toContain('md:hidden')
  })

  it('no queda texto menor a 12 px en la página', async () => {
    vi.mocked(sucursalService.getAll).mockResolvedValue({
      data: [{ id: 7, nombre: 'Centro', ventasMes: 5000, activo: true }],
    } as AxiosResponse)
    montar()
    await screen.findByText('Centro')
    rechazarTextosMenoresA12Px(document.querySelector('[data-mm="seller-sucursales"]')!)
  })

  it('el foco inicial cae en la ventana (role="dialog")', async () => {
    const user = userEvent.setup()
    montar()
    const dialogo = await abrirCrear(user)
    await waitFor(() => expect(document.activeElement).toBe(dialogo))
  })

  it('Tab y Mayús+Tab ciclan dentro de la ventana', async () => {
    const user = userEvent.setup()
    montar()
    const dialogo = await abrirCrear(user)
    await user.tab()
    expect(document.activeElement).toBe(within(dialogo).getByLabelText('Nombre'))
    await user.tab()
    expect(document.activeElement).toBe(within(dialogo).getByRole('button', { name: 'Continuar' }))
    await user.tab()
    expect(document.activeElement).toBe(within(dialogo).getByRole('button', { name: 'Cancelar' }))
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(within(dialogo).getByRole('button', { name: 'Continuar' }))
  })

  it('Escape cierra la ventana cuando no está enviando', async () => {
    const user = userEvent.setup()
    montar()
    await abrirCrear(user)
    await user.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  })

  it('Escape respeta enviando: no cierra mientras se crea la sucursal', async () => {
    vi.mocked(sucursalService.create).mockImplementation(() => new Promise(() => {}))
    const user = userEvent.setup()
    montar()
    const dialogo = await abrirCrear(user)
    await user.type(within(dialogo).getByLabelText('Nombre'), 'Norte')
    await avanzar(user, dialogo, 'Paso 2 de 3')
    await user.type(within(dialogo).getByLabelText('Ubicación'), 'Heredia')
    await avanzar(user, dialogo, 'Paso 3 de 3')
    await user.click(within(dialogo).getByRole('button', { name: 'Crear sucursal' }))
    await within(dialogo).findByRole('button', { name: 'Guardando…' })
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog', { name: 'Agregar sucursal' })).not.toBeNull()
    expect(within(dialogo).getByRole('button', { name: 'Cancelar' }).hasAttribute('disabled')).toBe(true)
  })
})
