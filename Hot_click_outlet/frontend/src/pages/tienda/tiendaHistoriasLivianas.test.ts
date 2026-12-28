import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import type { ReactElement, ReactNode } from 'react'

/**
 * El proyecto prueba en Node, sin DOM. Mini-montaje igual que `pasoSiguientePedido.test.ts`: hooks simples
 * que guardan las celdas entre pintados para poder abrir, reproducir y cerrar de verdad.
 */
const hooks = vi.hoisted(() => {
  const celdas: unknown[] = []
  let i = 0
  return {
    reiniciar() { celdas.length = 0; i = 0 },
    nuevoPintado() { i = 0 },
    useState(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
      return [celdas[n], (valor: unknown) => { celdas[n] = valor }]
    },
    useRef(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = { current: inicial }
      return celdas[n]
    },
  }
})
const useContenidoTienda = vi.hoisted(() => vi.fn())

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useRef: hooks.useRef,
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (clave: string) => clave }) }))
vi.mock('./contenidoTienda', () => ({ useContenidoTienda }))

import TiendaHistorias from './TiendaHistorias'
import ReproductorContenido from '@/pages/contenido/ReproductorContenido'
import type { ItemContenido } from './contenidoItems'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'

type PropsDeNodo = { children?: ReactNode; onClick?: () => void; ref?: (nodo: unknown) => void; [clave: string]: unknown }
type Nodo = ReactElement<PropsDeNodo>

/** Lista los elementos invocando también los componentes internos (Circulo, Visor, ImagenLiviana). */
function expandir(nodo: ReactNode): Nodo[] {
  if (Array.isArray(nodo)) return nodo.flatMap(expandir)
  if (!nodo || typeof nodo !== 'object' || !('props' in nodo)) return []
  const el = nodo as Nodo
  const tipo: unknown = el.type
  const hijos = typeof tipo === 'function' ? expandir((tipo as (props: PropsDeNodo) => ReactNode)(el.props)) : el.props.children
  return [el, ...expandir(hijos)]
}

function pintarTienda(lista: ItemContenido[]): Nodo[] {
  useContenidoTienda.mockReturnValue(lista)
  hooks.nuevoPintado()
  return expandir(TiendaHistorias({ slug: 'tienda-foto' }))
}

function htmlTienda(lista: ItemContenido[]): string {
  useContenidoTienda.mockReturnValue(lista)
  hooks.nuevoPintado()
  return renderToStaticMarkup(createElement(TiendaHistorias, { slug: 'tienda-foto' }))
}

function pintarReproductor(contenido: ContenidoPublico): Nodo[] {
  hooks.nuevoPintado()
  return expandir(ReproductorContenido({ contenido }))
}

const OCI = 'https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns-prueba/b/hotclick-media/o'
const FOTO = `${OCI}/contenido/abc.jpg`
const TIENDA = { slug: 'tienda-foto', nombre: 'Casa Luna', logoUrl: null, categoriaNegocio: null, estiloTienda: null }

const ITEM_FOTO: ItemContenido = { id: '1', titulo: 'Receta de pan', tipo: 'foto', posterUrl: FOTO, videoUrl: null, videoArchivoUrl: null }

const CONTENIDO_YOUTUBE: ContenidoPublico = {
  id: 9, tipo: 'DETRAS', titulo: 'Taller de barro', intro: '', pasos: [],
  imagenes: [FOTO], videoUrl: 'https://youtu.be/LXb3EKWsInQ', videoArchivoUrl: null, posterUrl: FOTO,
  vistas: 0, publicadoEn: null, tienda: TIENDA, productos: [],
}

const porEtiqueta = (nodos: Nodo[], texto: string) =>
  nodos.find((n) => typeof n.props['aria-label'] === 'string' && (n.props['aria-label'] as string).includes(texto))

beforeEach(() => {
  hooks.reiniciar()
  useContenidoTienda.mockReset()
})

describe('círculos de historias livianos', () => {
  it('piden la foto por el proxy a 64 px, nunca la original', () => {
    const html = htmlTienda([ITEM_FOTO])
    expect(html).toContain('srcSet="/api/img?')
    expect(html).toContain('sizes="64px"')
    expect(html).toContain('w=80 80w')
    expect(html).toContain('w=160 160w')
    expect(html).not.toContain('oraclecloud')
  })

  it('el título bajo el círculo queda a 12 px', () => {
    const html = htmlTienda([ITEM_FOTO])
    expect(html).toContain('text-[12px]')
    expect(html).not.toContain('text-[11px]')
  })

  it('usan aria-expanded (no aria-pressed) y, sin visor, no apuntan a nada', () => {
    const html = htmlTienda([ITEM_FOTO])
    expect(html).not.toContain('aria-pressed')
    expect(html).toContain('aria-expanded="false"')
    expect(html).not.toContain('aria-controls')
    expect(html).not.toContain('historia-visor')
  })

  it('al abrir existe el visor y el círculo activo apunta a él, con la foto abierta por el proxy', () => {
    const nodos = pintarTienda([ITEM_FOTO])
    const circulo = porEtiqueta(nodos, 'tiendaEstilo.historiaAbrir')
    expect(circulo).toBeTruthy()
    circulo?.props.onClick?.()

    const html = htmlTienda([ITEM_FOTO])
    expect(html).toContain('id="historia-visor"')
    expect(html).toContain('aria-controls="historia-visor"')
    expect(html).toContain('aria-expanded="true"')
    expect(html).toContain('sizes="(min-width: 560px) 560px, 100vw"')
    expect(html).toContain('w=480 480w')
    expect(html).toContain('w=640 640w')
    expect(html).toContain('w=800 800w')
  })

  it('al tocar Cerrar el foco vuelve al círculo que abrió el visor', () => {
    const nodos = pintarTienda([ITEM_FOTO])
    const circulo = porEtiqueta(nodos, 'tiendaEstilo.historiaAbrir')
    expect(circulo).toBeTruthy()
    const botonFalso = { focus: vi.fn() }
    circulo?.props.ref?.(botonFalso)
    circulo?.props.onClick?.()

    const abiertos = pintarTienda([ITEM_FOTO])
    const cerrar = abiertos.find((n) => n.type === 'button' && n.props.children === 'tiendaEstilo.historiaCerrar')
    expect(cerrar).toBeTruthy()
    cerrar?.props.onClick?.()
    expect(botonFalso.focus).toHaveBeenCalledTimes(1)
  })
})

describe('reproductor de contenido liviano y con foco', () => {
  it('la miniatura de YouTube se ve tal cual y el iframe no existe antes de reproducir', () => {
    const nodos = pintarReproductor(CONTENIDO_YOUTUBE)
    const imagenes = nodos.filter((n) => n.type === 'img')
    expect(imagenes).toHaveLength(1)
    expect(imagenes[0]?.props.src).toBe('https://i.ytimg.com/vi/LXb3EKWsInQ/hqdefault.jpg')
    expect(nodos.some((n) => n.type === 'iframe')).toBe(false)
    const svg = nodos.find((n) => n.type === 'svg')
    expect(svg?.props['aria-hidden']).toBe('true')
  })

  it('al reproducir desaparece el botón y el foco pasa al reproductor', () => {
    const nodos = pintarReproductor(CONTENIDO_YOUTUBE)
    const play = porEtiqueta(nodos, 'navegacionV2.contenido.reproducir')
    expect(play).toBeTruthy()
    play?.props.onClick?.()

    const abiertos = pintarReproductor(CONTENIDO_YOUTUBE)
    expect(porEtiqueta(abiertos, 'navegacionV2.contenido.reproducir')).toBeUndefined()
    const iframe = abiertos.find((n) => n.type === 'iframe')
    expect(iframe).toBeTruthy()
    const iframeFalso = { focus: vi.fn() }
    iframe?.props.ref?.(iframeFalso)
    expect(iframeFalso.focus).toHaveBeenCalledTimes(1)
  })

  it('sin video, la portada se pide por el proxy y eager como antes', () => {
    const nodos = pintarReproductor({ ...CONTENIDO_YOUTUBE, videoUrl: null })
    const imagenes = nodos.filter((n) => n.type === 'img')
    expect(imagenes).toHaveLength(1)
    expect(imagenes[0]?.props.loading).toBe('eager')
    expect(imagenes[0]?.props.srcSet).toContain('/api/img?')
    expect(imagenes[0]?.props.sizes).toBe('(min-width: 768px) 720px, 100vw')
    expect(imagenes[0]?.props.src).not.toContain('oraclecloud')
  })
})
