// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { HelmetProvider } from 'react-helmet-async'

const porToken = vi.fn()
const confirmarRecibido = vi.fn()

vi.mock('@/services/seguimientoPedidoService', () => ({
  seguimientoPedidoService: {
    porToken: (token: string) => porToken(token),
    confirmarRecibido: (token: string) => confirmarRecibido(token),
  },
}))
vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (clave: string) => clave, i18n: { language: 'es' } }),
}))
vi.mock('@/layouts/MainLayout', () => ({ default: ({ children }: { children: React.ReactNode }) => <>{children}</> }))
vi.mock('./PaqueteSeguimientoCard', () => ({ default: () => <li /> }))
vi.mock('./seguimientoHelpers', () => ({
  RUTA_CREAR_CUENTA: '/registro',
  contarEntregados: () => 0,
  formatearFecha: () => '',
  seguimientoDesdeRespuesta: (data: unknown) => data,
  tokenConFormatoValido: () => true,
}))

import SeguimientoPedidoPage from '../SeguimientoPedidoPage'

const pedido = { numeroPedido: 'HC-1', paquetes: [{ tienda: 'A', puedeConfirmarRecibido: true }] }

describe('SeguimientoPedidoPage · confirmar recibido', () => {
  afterEach(cleanup)

  it('el botón vuelve habilitado si la reconsulta sigue ofreciendo un paquete', async () => {
    porToken.mockResolvedValue({ data: pedido })
    confirmarRecibido.mockResolvedValue({})
    render(
      <HelmetProvider>
        <MemoryRouter initialEntries={['/seguimiento/abc']}>
          <Routes><Route path="/seguimiento/:token" element={<SeguimientoPedidoPage />} /></Routes>
        </MemoryRouter>
      </HelmetProvider>,
    )
    const boton = () => screen.getByRole('button', { name: /confirmar/i }) as HTMLButtonElement
    await waitFor(() => expect(boton()).toBeTruthy())
    fireEvent.click(boton())

    await waitFor(() => expect(porToken).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(boton().disabled).toBe(false))
    fireEvent.click(boton())
    expect(confirmarRecibido).toHaveBeenCalledTimes(2)
  })
})
