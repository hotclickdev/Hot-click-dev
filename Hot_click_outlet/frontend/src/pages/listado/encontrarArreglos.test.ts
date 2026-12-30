import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { Route, Routes, StaticRouter } from 'react-router-dom'
import { HelmetProvider } from 'react-helmet-async'
import { I18nextProvider } from 'react-i18next'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import { ToastProvider } from '@/components/ui/Toast'
import BotonAsistente from '@/pages/home/encontrar/BotonAsistente'
import BuscadorTiendas from '@/pages/home/marcasV2/BuscadorTiendas'
import VistaProductos from '@/pages/home/navegacionV2/VistaProductos'
import MarcaPage from '@/pages/marca/MarcaPage'
import ListadoProductosPage from './ListadoProductosPage'

const migas = vi.hoisted(() => vi.fn())
vi.mock('@/components/comprador/header/migasContexto', () => ({ usePublicarMigas: migas }))
vi.mock('@/layouts/MainLayout', () => ({ default: ({ children }: { children: ReactNode }) => children }))

/** Arreglos de «Encontrar» (QA de la fase A): lo que se ve en el HTML. El foco y los estilos calculados van en `tests/encontrar-v3.spec.ts`. */
const SLUG_LARGO = `prueba-qa-${'tienda-de-nombre-muy-largo-'.repeat(3)}x`
const PRODUCTOS = [
  { id: 1, nombre: 'PRUEBA QA Uno', precio: 9000, stock: 5, empresaSlug: SLUG_LARGO, empresaNombre: `PRUEBA QA ${'Tienda larga '.repeat(9)}`, marcaId: 3, marcaNombre: 'Acme' },
  { id: 2, nombre: 'PRUEBA QA Dos', precio: 3000, stock: 5, empresaSlug: 'casa-verde', empresaNombre: 'Casa Verde' },
]

function dibujar(nodo: ReactNode, url: string, datos: [unknown[], unknown][] = []) {
  const cliente = new QueryClient()
  for (const [clave, valor] of datos) cliente.setQueryData(clave, valor)
  return renderToStaticMarkup(
    createElement(HelmetProvider, null,
      createElement(QueryClientProvider, { client: cliente },
        createElement(I18nextProvider, { i18n },
          createElement(StaticRouter, { location: url }, createElement(ToastProvider, null, nodo))))),
  )
}

const dibujarMarca = (datos: [unknown[], unknown][]) => {
  dibujar(createElement(Routes, null, createElement(Route, { path: '/marca/:id', element: createElement(MarcaPage) })), '/marca/3', datos)
  return (migas.mock.lastCall?.[0] as { actual?: string }).actual
}

beforeEach(() => { vi.stubEnv('VITE_FF_ENCONTRAR_V3', 'true') })
afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals();migas.mockClear() })

describe('listado único', () => {
  const listado = (url: string) => dibujar(createElement(ListadoProductosPage), url, [
    [['listado-productos', '', ''], PRODUCTOS], [['listado-productos', '', '3'], [PRODUCTOS[0]]], [['marcas-publicas'], []],
  ])

  it('A1: con una tienda de slug largo salen sus productos y el selector la deja elegida', () => {
    expect(SLUG_LARGO.length).toBeGreaterThan(60)
    const html = listado(`/productos?tienda=${SLUG_LARGO}`)
    expect(html).toContain('PRUEBA QA Uno')
    expect(html).not.toContain('PRUEBA QA Dos')
    expect(html).toMatch(new RegExp(`<option value="${SLUG_LARGO}" selected=""`))
  })

  it('M4: ?marcaId=0003 es la marca 3', () => {
    const html = listado('/productos?marcaId=0003')
    expect(html).toContain('PRUEBA QA Uno')
    expect(html).toContain('Marca: Acme')
    expect(html).not.toContain('0003')
  })

  it('M2: las filas de chips dejan 4 px arriba y abajo para el anillo de foco', () => {
    const filas = [...listado('/productos').matchAll(/class="([^"]*overflow-x-auto[^"]*)"/g)].map((m) => m[1].split(' '))
    expect(filas.length).toBeGreaterThan(0)
    for (const clases of filas) expect(clases).toEqual(expect.arrayContaining(['py-1', '-my-1']))
  })

  it('M1: el título puede recibir el foco cuando no quedan chips', () => {
    expect(listado('/productos')).toMatch(/<h1 tabindex="-1"/)
  })
})

describe('M3: miga de la página de marca', () => {
  it('mientras carga no dice que la marca no existe', () => {
    expect(dibujarMarca([])).toBeUndefined()
  })
  it('con la marca cargada dice su nombre; si no existe, lo avisa', () => {
    expect(dibujarMarca([[['marcas-publicas'], [{ id: 3, nombreMarca: 'Acme' }]]])).toBe('Acme')
    expect(dibujarMarca([[['marcas-publicas'], []], [['listado-productos', '', '3'], []]])).toBe('No encontramos esa marca')
  })
})

describe('M5: nombre accesible del botón del asistente', () => {
  it('con texto, el nombre es el texto que se ve; solo con ícono, lleva aria-label', () => {
    const conTexto = dibujar(createElement(BotonAsistente, { conTexto: true }), '/')
    expect(conTexto).toContain('Preguntale a Hot')
    expect(conTexto).not.toContain('aria-label')
    expect(dibujar(createElement(BotonAsistente), '/')).toContain('aria-label="Abrir el asistente de HotClick"')
  })
})

describe('lo que también se usa con la bandera apagada', () => {
  it('M7: el buscador de tiendas usa hc-input-libre solo con la bandera encendida', () => {
    const campo = () => /<input[^>]*class="([^"]*)"/.exec(dibujar(createElement(BuscadorTiendas), '/'))?.[1]
    expect(campo()).toContain('hc-input-libre')
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    expect(campo()).toBe('min-w-0 flex-1 bg-transparent text-[14px] text-hc-n-900 outline-none placeholder:text-hc-n-600')
  })

  it('punto 3: la pestaña Productos enlaza al listado único solo con la bandera encendida', () => {
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: () => {}, removeItem: () => {} })
    const vista = () => dibujar(createElement(VistaProductos), '/?vista=productos')
    expect(vista()).toContain('href="/productos"')
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    expect(vista()).not.toContain('href="/productos"')
  })
})
