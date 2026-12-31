// @vitest-environment jsdom
import { act, createElement } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NuevaBodegaPage } from './NuevaBodegaPage'
import type { UbicacionDespacho } from './ubicacionDespachoHelpers'

const direccionMock = vi.hoisted(() => vi.fn())

vi.mock('./direccionInversa', () => ({ direccionDePunto: direccionMock }))
vi.mock('./bodegasVendedorApi', () => ({ crearBodegaVendedor: vi.fn() }))
vi.mock('./sugerenciasBodega', () => ({ cargarSugerenciasBodega: vi.fn(async () => ({})) }))
vi.mock('./MapaBodega', () => ({
  default: (props: { onCambio: (lat: number, lng: number, origen: string) => void }) => createElement('button', {
    type: 'button',
    onClick: () => props.onCambio(9.9, -84.1, 'mapa'),
  }, 'Mover pin'),
}))
vi.mock('./CamposUbicacion', () => ({
  InterruptorRetiro: () => null,
  default: (props: { ubicacion: UbicacionDespacho }) => createElement('output', null,
    [props.ubicacion.provincia, props.ubicacion.canton, props.ubicacion.distrito].join('|')),
}))
vi.mock('./EnvioPropioCampos', () => ({ default: () => null }))

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

let contenedor: HTMLDivElement
let raiz: Root

beforeEach(() => {
  contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  raiz = createRoot(contenedor)
})

afterEach(async () => {
  await act(async () => { raiz.unmount() })
  contenedor.remove()
  vi.clearAllMocks()
})

async function moverPin() {
  const boton = [...contenedor.querySelectorAll('button')].find((b) => b.textContent === 'Mover pin')
  await act(async () => { boton!.dispatchEvent(new MouseEvent('click', { bubbles: true })) })
}

const division = () => contenedor.querySelector('output')?.textContent

describe('NuevaBodegaPage: mover el pin y no hallar la dirección', () => {
  it('no conserva provincia, cantón ni distrito del punto anterior', async () => {
    direccionMock.mockResolvedValueOnce({
      direccion: { provincia: 'San José', canton: 'Montes de Oca', distrito: 'San Pedro' },
    })
    direccionMock.mockResolvedValueOnce({ error: 'direccionError' })
    await act(async () => {
      raiz.render(createElement(MemoryRouter, null,
        createElement(NuevaBodegaPage, { volverA: '/vender/bodegas', soloFormulario: true })))
    })
    await vi.waitFor(() => expect(contenedor.textContent).toContain('Mover pin'))

    await moverPin()
    expect(division()).toBe('San José|Montes de Oca|San Pedro')

    await moverPin()
    expect(division()).toBe('||')
  })
})
