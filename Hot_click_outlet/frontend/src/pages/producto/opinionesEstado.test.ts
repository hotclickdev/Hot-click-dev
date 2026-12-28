import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { createElement, type ReactElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import OpinionesProducto from './OpinionesProducto'
import { vistaOpiniones, type CargaOpiniones } from './opinionesEstado'

/**
 * El proyecto prueba en Node, sin DOM. Este mini-montaje guarda los hooks del componente entre pintados para poder
 * tocar su botón «Reintentar» de verdad y volver a pintarlo tras cada cambio de estado (mismo montaje que
 * `pasoSiguientePedido.test.ts`).
 */
const hooks = vi.hoisted(() => {
  const celdas: unknown[] = []
  const limpiezas = new Map<number, () => void>()
  let i = 0
  return {
    reiniciar() { celdas.length = 0; limpiezas.clear(); i = 0 },
    nuevoPintado() { i = 0 },
    desmontar() { for (const limpiar of limpiezas.values()) limpiar(); limpiezas.clear() },
    useState(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
      return [celdas[n], (valor: unknown) => { celdas[n] = typeof valor === 'function' ? (valor as (anterior: unknown) => unknown)(celdas[n]) : valor }]
    },
    useRef(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = { current: inicial }
      return celdas[n]
    },
    useEffect(efecto: () => (() => void) | void, deps: readonly unknown[]) {
      const n = i++
      const previas = celdas[n] as readonly unknown[] | undefined
      if (previas?.every((d, k) => Object.is(d, deps[k]))) return
      limpiezas.get(n)?.()
      limpiezas.delete(n)
      celdas[n] = deps
      const limpiar = efecto()
      if (limpiar) limpiezas.set(n, limpiar)
    },
  }
})
const getResenas = vi.hoisted(() => vi.fn())
/** La fábrica de `react-i18next` corre antes de que `@/i18n` termine de cargar; pasa por este puente. */
type PuenteT = { t: (clave: string, opciones?: Record<string, unknown>) => string }
const i18nReal = vi.hoisted(() => ({ t: ((clave: string) => clave) as PuenteT['t'] }))

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useRef: hooks.useRef,
  useEffect: hooks.useEffect,
}))
vi.mock('react-i18next', () => ({
  initReactI18next: { type: '3rd-party', init: () => {} },
  useTranslation: () => ({ t: i18nReal.t }),
}))
vi.mock('@/services/testimonioService', () => ({ testimonioService: { getResenasProducto: getResenas } }))

i18nReal.t = (clave: string, opciones?: Record<string, unknown>) => i18n.t(clave, opciones)

const listo = (cantidad: number): CargaOpiniones => ({
  estado: 'listo',
  productoId: 7,
  opiniones: Array.from({ length: cantidad }, (_, i) => ({ id: String(i + 1), autor: `A${i}`, comentario: `C${i}`, calificacion: 5 })),
})

describe('opiniones de la ficha · qué se muestra (QA C-26 de «Mis pedidos»)', () => {
  it('sin productoId no se pide nada y no hay error: espacio vacío', () => {
    expect(vistaOpiniones(undefined, { estado: 'cargando', productoId: null })).toBe('vacio')
    expect(vistaOpiniones(undefined, { estado: 'error', productoId: 7 })).toBe('vacio')
  })

  it('cargando y error tienen su propio espacio, nunca «Todavía no tiene opiniones»', () => {
    expect(vistaOpiniones(7, { estado: 'cargando', productoId: 7 })).toBe('cargando')
    expect(vistaOpiniones(7, { estado: 'error', productoId: 7 })).toBe('error')
    expect(vistaOpiniones(7, listo(0))).toBe('vacio')
    expect(vistaOpiniones(7, listo(3))).toBe('lista')
  })

  it('una respuesta de otro producto se ignora: se sigue mostrando carga', () => {
    expect(vistaOpiniones(8, listo(3))).toBe('cargando')
    expect(vistaOpiniones(8, { estado: 'error', productoId: 7 })).toBe('cargando')
  })
})

describe('opiniones de la ficha · componente', () => {
  it('mientras carga muestra un espacio con role="status" y no dice que no hay opiniones', () => {
    getResenas.mockReturnValue(new Promise(() => {}))
    const html = renderToStaticMarkup(createElement(OpinionesProducto, { productoId: 7 }))
    expect(html).toContain('role="status"')
    expect(html).toContain('aria-busy="true"')
    expect(html).not.toContain(i18n.t('product.opinionesVacioTitulo'))
  })

  it('sin productoId no se muestra el error de conexión', () => {
    const html = renderToStaticMarkup(createElement(OpinionesProducto, { productoId: undefined }))
    expect(html).not.toContain(i18n.t('comprador.seguimiento.errorTexto'))
    expect(html).not.toContain('role="status"')
  })

  it('el fallo de red muestra el aviso con «Reintentar» de 44 px y al tocarlo vuelve a pedir', async () => {
    getResenas.mockRejectedValueOnce(new Error('sin red')).mockResolvedValueOnce(RESENAS)
    pintar(7)
    expect(getResenas).toHaveBeenCalledTimes(1)
    await esperar()
    let nodos = pintar(7)
    expect(conTexto(nodos, i18n.t('comprador.seguimiento.errorTexto'))).toBeDefined()
    const botonReintentar = nodos.find((n) => n.props.onClick && String(n.props.className).includes('h-[44px]'))
    expect(botonReintentar?.props.children).toBe(i18n.t('comprador.seguimiento.reintentar'))
    expect(getResenas).toHaveBeenCalledTimes(1)
    botonReintentar!.props.onClick!()
    nodos = pintar(7)
    expect(getResenas).toHaveBeenCalledTimes(2)
    expect(getResenas.mock.calls[1]?.[0]).toBe(7)
    expect(conTexto(nodos, i18n.t('comprador.seguimiento.errorTexto'))).toBeUndefined()
    await esperar()
    nodos = pintar(7)
    expect(conTexto(nodos, i18n.t('comprador.seguimiento.errorTexto'))).toBeUndefined()
    expect(conTexto(nodos, 'Buen producto')).toBeDefined()
  })

  it('el número repetido junto a cada barra está oculto para lectores de pantalla', async () => {
    getResenas.mockResolvedValue(RESENAS)
    pintar(7, true)
    await esperar()
    const nodos = pintar(7, true)
    const contadores = nodos.filter((n) => String(n.props.className).includes('w-6 shrink-0 text-right'))
    expect(contadores).toHaveLength(5)
    expect(contadores.every((n) => n.props['aria-hidden'] === 'true')).toBe(true)
  })
})

/** Reseñas como las que entrega `/testimonios/producto/:id/resenas`. */
const RESENAS = { data: [{ id: '9', nombreUsuario: 'Ana', comentario: 'Buen producto', calificacion: 5 }] }

type Nodo = ReactElement<{ children?: ReactNode; className?: string; onClick?: () => void; [clave: string]: unknown }>

function aplanar(nodo: ReactNode): Nodo[] {
  if (Array.isArray(nodo)) return nodo.flatMap(aplanar)
  if (!nodo || typeof nodo !== 'object' || !('props' in nodo)) return []
  const elemento = nodo as unknown as ReactElement<Record<string, unknown>>
  if (typeof elemento.type === 'function') return aplanar((elemento.type as (props: unknown) => ReactNode)(elemento.props))
  return [elemento, ...aplanar(elemento.props.children as ReactNode)]
}

/** Pinta el componente: corre el efecto (que pide las reseñas) y devuelve su árbol aplanado. */
function pintar(productoId: number | undefined, conBarras = false): Nodo[] {
  hooks.nuevoPintado()
  return aplanar(OpinionesProducto({ productoId, conBarras }))
}

const conTexto = (nodos: Nodo[], texto: string) => nodos.find((n) => n.props.children === texto)

/** Deja correr los microtasks del `.then`/`.catch` del pedido de reseñas. */
const esperar = () => new Promise<void>((resuelto) => setTimeout(resuelto, 0))

beforeEach(() => {
  hooks.reiniciar()
  getResenas.mockReset()
})
afterEach(() => hooks.desmontar())