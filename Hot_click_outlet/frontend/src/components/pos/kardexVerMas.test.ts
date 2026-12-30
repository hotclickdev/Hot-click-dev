// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
const kardex = vi.fn()
vi.mock('@/services/productService', () => ({
  KARDEX_POR_PAGINA: 50,
  productService: { kardex: (...a: unknown[]) => kardex(...a) },
}))
vi.mock('@/hooks/useFocusTrap', () => ({ useFocusTrap: () => {} }))

import KardexDrawer from './KardexDrawer'

const pagina = (desde: number, cuantos: number) =>
  Array.from({ length: cuantos }, (_, i) => ({ id: desde + i, tipo: 'VENTA', referencia: `ref-${desde + i}` }))
const abrir = () => render(createElement(KardexDrawer, { producto: { id: 9, nombre: 'Taza' } as never, onClose: () => {} }))
const verMas = () => screen.queryByRole('button', { name: 'pos.kardex.verMas' })

describe('kardex: ver más movimientos', () => {
  beforeEach(() => { kardex.mockReset() })
  afterEach(cleanup)

  it('con menos de una página completa no ofrece ver más', async () => {
    kardex.mockResolvedValueOnce(pagina(1, 3))
    abrir()
    await screen.findByText('ref-1')
    expect(verMas()).toBeNull()
  })

  it('pide la página siguiente, la suma sin repetir y deja de ofrecer al terminar', async () => {
    // La 2.ª página repite el último movimiento: entró uno nuevo entre las dos consultas.
    kardex.mockResolvedValueOnce(pagina(1, 50)).mockResolvedValueOnce(pagina(50, 3))
    abrir()
    await screen.findByText('ref-1')
    fireEvent.click(verMas()!)
    await screen.findByText('ref-52')
    expect(kardex).toHaveBeenLastCalledWith(9, 1)
    expect(screen.getAllByText('ref-50')).toHaveLength(1)
    expect(verMas()).toBeNull()
  })

  it('si la página siguiente falla conserva lo cargado y permite reintentar', async () => {
    kardex.mockResolvedValueOnce(pagina(1, 50)).mockRejectedValueOnce(new Error('red')).mockResolvedValueOnce(pagina(51, 1))
    abrir()
    await screen.findByText('ref-1')
    fireEvent.click(verMas()!)
    await screen.findByText('pos.kardex.errorCargar')
    expect(screen.getByText('ref-1')).toBeTruthy()
    await waitFor(() => expect(verMas()).not.toBeNull())
    fireEvent.click(verMas()!)
    await screen.findByText('ref-51')
    expect(kardex).toHaveBeenLastCalledWith(9, 1)
  })
})
