// @vitest-environment jsdom
import { act, createElement, type ReactElement, type ReactNode } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { urlBuscarEnGoogleMaps } from './mapaEntradaHelpers'
import { consultaBuscador } from './mapaBodegaHelpers'
import { NuevaBodegaPage } from './NuevaBodegaPage'
import MapaBodega from './MapaBodega'

const crearBodegaMock = vi.hoisted(() => vi.fn(async (): Promise<unknown> => {
  throw new Error('fallo')
}))

vi.mock('leaflet', () => ({
  default: {
    divIcon: () => ({}),
    map: () => ({
      on: vi.fn(),
      setView: vi.fn(),
      getZoom: () => 8,
      invalidateSize: vi.fn(),
      remove: vi.fn(),
    }),
    tileLayer: () => ({ on: vi.fn(), addTo: vi.fn() }),
    marker: () => ({
      on: vi.fn(),
      addTo: vi.fn(),
      setLatLng: vi.fn(),
      remove: vi.fn(),
      getLatLng: () => ({ lat: 0, lng: 0 }),
    }),
  },
}))
vi.mock('leaflet/dist/leaflet.css', () => ({}))
vi.mock('./bodegasVendedorApi', () => ({ crearBodegaVendedor: crearBodegaMock }))
vi.mock('./FormularioPorPasos', () => ({
  default: (props: {
    children?: ReactNode
    onPasoChange: (paso: number) => void
    onFinalizar: () => void | Promise<void>
  }) => createElement('div', null,
    props.children,
    createElement('button', { type: 'button', onClick: () => props.onPasoChange(1) }, 'Ir a ubicación'),
    createElement('button', { type: 'button', onClick: () => { void props.onFinalizar() } }, 'Finalizar'),
  ),
}))
vi.mock('./CamposUbicacion', () => ({
  default: (props: { onChange: (u: Record<string, unknown>) => void }) => createElement('button', {
    type: 'button',
    onClick: () => props.onChange({
      provincia: 'San José',
      canton: 'Montes de Oca',
      distrito: 'San Pedro',
      direccionExacta: 'Calle 1',
      permiteRetiroCliente: false,
    }),
  }, 'Elegir ubicación'),
}))
vi.mock('./EnvioPropioCampos', () => ({
  default: () => createElement('div', null),
}));

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

function pintar(sugerenciaBusqueda?: string, modo?: 'bodega' | 'entrega') {
  return renderToStaticMarkup(createElement(MapaBodega, {
    latitud: null,
    longitud: null,
    onCambio: vi.fn(),
    sugerenciaBusqueda,
    modo,
  }))
}

const hrefGoogle = (consulta: string) => urlBuscarEnGoogleMaps(consulta).replaceAll('&', '&amp;')

let contenedor: HTMLDivElement
let raiz: Root
let fetchMock: ReturnType<typeof vi.fn>

beforeEach(() => {
  contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  raiz = createRoot(contenedor)
  fetchMock = vi.fn(async () => ({ status: 200, ok: true, json: async () => [] }))
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(async () => {
  await act(async () => { raiz.unmount() })
  contenedor.remove()
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})

function consultaBuscada() {
  const url = new URL(String(fetchMock.mock.calls[0]?.[0]))
  return url.searchParams.get('q')
}

async function montar(nodo: ReactElement) {
  await act(async () => { raiz.render(nodo) })
}

async function clic(elemento: Element) {
  await act(async () => { elemento.dispatchEvent(new MouseEvent('click', { bubbles: true })) })
}

async function escribir(input: HTMLInputElement, valor: string) {
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set
  await act(async () => {
    setter?.call(input, valor)
    input.dispatchEvent(new Event('input', { bubbles: true }))
  })
}

describe('MapaBodega: sugerencia de la zona elegida', () => {
  it('prellena el buscador y el enlace de Google Maps con la sugerencia', () => {
    const sugerencia = 'Paraíso, Cartago, Costa Rica'
    const html = pintar(sugerencia)
    expect(html).toContain(`value="${sugerencia}"`)
    expect(html).toContain(`href="${hrefGoogle(sugerencia)}"`)
  })

  it('sin sugerencia deja el buscador vacío', () => {
    expect(pintar()).toContain('type="search"')
    expect(pintar()).toContain('value=""')
  })

  it('en modo entrega ignora la sugerencia', () => {
    const html = pintar('Paraíso, Cartago, Costa Rica', 'entrega')
    expect(html).not.toContain('Paraíso, Cartago, Costa Rica')
    expect(html).toContain(`href="${hrefGoogle('')}"`)
  })

  it('no pisa el texto que el usuario escribió manualmente', () => {
    expect(consultaBuscador('San José centro', true, 'Paraíso, Cartago, Costa Rica')).toBe('San José centro')
    expect(consultaBuscador('', true, 'Paraíso, Cartago, Costa Rica')).toBe('')
  })

  it('usa la sugerencia mientras el usuario no ha editado el buscador', () => {
    expect(consultaBuscador('', false, 'Paraíso, Cartago, Costa Rica')).toBe('Paraíso, Cartago, Costa Rica')
    expect(consultaBuscador('', false)).toBe('')
  })

  it('al escribir en el buscador conserva lo editado, actualiza el enlace y busca ese texto', async () => {
    await montar(createElement(MapaBodega, {
      latitud: null,
      longitud: null,
      onCambio: vi.fn(),
      sugerenciaBusqueda: 'Paraíso, Cartago, Costa Rica',
    }))
    const input = contenedor.querySelector<HTMLInputElement>('input[type="search"]')
    expect(input?.value).toBe('Paraíso, Cartago, Costa Rica')

    await escribir(input!, 'San José centro')
    expect(input?.value).toBe('San José centro')
    const enlace = contenedor.querySelector<HTMLAnchorElement>('a[href*="google.com/maps/search"]')
    expect(enlace?.getAttribute('href')).toBe(urlBuscarEnGoogleMaps('San José centro'))

    const form = input!.closest('form')!
    await act(async () => {
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
      await Promise.resolve()
    })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(consultaBuscada()).toBe('San José centro')
  })

  it('al enviar sin editar busca la sugerencia de la zona elegida', async () => {
    await montar(createElement(MapaBodega, {
      latitud: null,
      longitud: null,
      onCambio: vi.fn(),
      sugerenciaBusqueda: 'Paraíso, Cartago, Costa Rica',
    }))
    const input = contenedor.querySelector<HTMLInputElement>('input[type="search"]')!
    const form = input.closest('form')!
    await act(async () => {
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
      await Promise.resolve()
    })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(consultaBuscada()).toBe('Paraíso, Cartago, Costa Rica')
  })

  it('NuevaBodegaPage pasa distrito, cantón y provincia al mapa y anuncia el error con role=alert', async () => {
    await montar(createElement(MemoryRouter, null,
      createElement(NuevaBodegaPage, { volverA: '/vender/bodegas', soloFormulario: true }),
    ))
    const boton = (texto: string) => [...contenedor.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === texto)
    await clic(boton('Ir a ubicación')!)
    await act(async () => { await Promise.resolve() })
    await clic(boton('Elegir ubicación')!)
    await act(async () => { await Promise.resolve() })

    const input = contenedor.querySelector<HTMLInputElement>('input[type="search"]')
    expect(input?.value).toBe('San Pedro, Montes de Oca, San José')

    const registroError = vi.spyOn(console, 'error').mockImplementation(() => {})
    await clic(boton('Finalizar')!)
    await act(async () => { await Promise.resolve() })
    const alerta = contenedor.querySelector('[role="alert"]')
    expect(alerta?.textContent).toBe('No se pudo guardar la bodega.')
    registroError.mockRestore()
  })
})
