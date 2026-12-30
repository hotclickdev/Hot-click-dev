import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { Route, Routes, StaticRouter } from 'react-router-dom'
import { HelmetProvider } from 'react-helmet-async'
import { I18nextProvider } from 'react-i18next'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import { ToastProvider } from '@/components/ui/Toast'
import ContenidoPage from '../ContenidoPage'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'

const migas = vi.hoisted(() => vi.fn())
const obtener = vi.hoisted(() => vi.fn(() => new Promise(() => {})))
const listar = vi.hoisted(() => vi.fn(() => new Promise(() => {})))

type PropsEstado = {
  titulo: string
  texto?: string
  accion?: { texto: string; to?: string; href?: string; onClick?: () => void }
}

const estado = vi.hoisted(() => ({ ultimo: undefined as PropsEstado | undefined }))

vi.mock('@/components/comprador/header/migasContexto', () => ({ usePublicarMigas: migas }))
vi.mock('@/layouts/MainLayout', () => ({ default: ({ children }: { children: ReactNode }) => children }))
vi.mock('@/components/comprador/useAgregarConHoja', () => ({ useAgregarConHoja: () => () => undefined }))
vi.mock('@/components/comprador/estados/EstadoVacio', async () => {
  const { createElement } = await import('react')
  return {
    default: (props: PropsEstado) => {
      estado.ultimo = props
      return createElement(
        'div',
        null,
        createElement('h1', null, props.titulo),
        props.texto ? createElement('p', null, props.texto) : null,
        props.accion
          ? props.accion.onClick
            ? createElement('button', { type: 'button', onClick: props.accion.onClick }, props.accion.texto)
            : createElement('a', { href: props.accion.to ?? props.accion.href }, props.accion.texto)
          : null,
      )
    },
  }
})
vi.mock('@/services/contenidoPublicoService', () => ({
  contenidoPublicoService: { obtener, listar },
}))

const claveDetalle = (id: string) => ['contenido-publico', 'detalle', id] as const

function pintar(id: string, sembrar?: (cliente: QueryClient) => void, cliente?: QueryClient): string {
  const clienteUsado = cliente ?? new QueryClient()
  sembrar?.(clienteUsado)
  return renderToStaticMarkup(
    createElement(HelmetProvider, null,
      createElement(QueryClientProvider, { client: clienteUsado },
        createElement(I18nextProvider, { i18n },
          createElement(StaticRouter, { location: `/contenido/${id}` }, createElement(ToastProvider, null,
            createElement(Routes, null,
              createElement(Route, { path: '/contenido/:id', element: createElement(ContenidoPage) }))))))),
  )
}

function sembrarError(cliente: QueryClient, fetchStatus: 'idle' | 'fetching' = 'idle') {
  const consulta = cliente.getQueryCache().build(cliente, { queryKey: claveDetalle('5') })
  consulta.setState({
    data: undefined, dataUpdateCount: 0, dataUpdatedAt: 0,
    error: new Error('fallo de red'), errorUpdateCount: 1, errorUpdatedAt: 1,
    fetchFailureCount: 0, fetchFailureReason: null, fetchMeta: null, isInvalidated: false,
    status: 'error', fetchStatus,
  })
}

const contenido = {
  id: 5,
  tipo: 'CONSEJO',
  titulo: 'Cómo montar una prensa francesa',
  intro: 'Una intro sencilla.',
  pasos: ['Moler el café', 'Servir y esperar'],
  imagenes: [],
  videoUrl: null,
  videoArchivoUrl: null,
  posterUrl: null,
  vistas: 0,
  publicadoEn: null,
  tienda: { slug: 'cafe-tico', nombre: 'Café Tico', logoUrl: null, categoriaNegocio: 'Comida', estiloTienda: null },
  productos: [{ id: 7, nombre: 'Prensa francesa', precio: 2500, imagenUrl: null }],
} satisfies ContenidoPublico

function sembrarContenido(cliente: QueryClient) {
  cliente.setQueryData(claveDetalle('5'), contenido)
}

afterEach(() => {
  migas.mockClear()
  obtener.mockClear()
  listar.mockClear()
  estado.ultimo = undefined
})

describe('ContenidoPage: fallo de conexión vs contenido inexistente', () => {
  it('mientras carga no dice que no se encontró', () => {
    expect(pintar('5')).not.toContain(i18n.t('navegacionV2.contenido.noEncontrado'))
  })

  it('un fallo de red muestra el aviso de error con un botón de Reintentar (que es un botón, no un enlace)', () => {
    const html = pintar('5', sembrarError)
    expect(html).toContain(i18n.t('common.error'))
    expect(html).toMatch(new RegExp(`<button[^>]*>${i18n.t('common.retry')}</button>`))
    expect(html).not.toContain(i18n.t('navegacionV2.contenido.noEncontrado'))
    expect(html).not.toContain(i18n.t('navegacionV2.contenido.noEncontradoNota'))
  })

  it('un 404 (contenido apagado) sigue diciendo que no se encontró, sin botón de Reintentar', () => {
    const html = pintar('5', (cliente) => { cliente.setQueryData(claveDetalle('5'), null) })
    expect(html).toContain(i18n.t('navegacionV2.contenido.noEncontrado'))
    expect(html).toContain(i18n.t('navegacionV2.contenido.noEncontradoNota'))
    expect(html).not.toContain(i18n.t('common.retry'))
  })
})

describe('ContenidoPage: reintento sin contar vistas de más', () => {
  it('la consulta real queda configurada sin reintentos automáticos, sin refetch al enfocar ni al remontar con error', () => {
    const cliente = new QueryClient()
    pintar('5', sembrarError, cliente)
    const opciones = cliente.getQueryCache().find({ queryKey: claveDetalle('5') })?.options as
      | Partial<{ retry: unknown; refetchOnWindowFocus: unknown; retryOnMount: unknown }>
      | undefined
    expect(opciones?.retry).toBe(false)
    expect(opciones?.refetchOnWindowFocus).toBe(false)
    expect(opciones?.retryOnMount).toBe(false)
  })

  it('mientras hay un reintento en curso, el botón no lanza otra consulta', async () => {
    const cliente = new QueryClient()
    pintar('5', (clienteSembrada) => sembrarError(clienteSembrada, 'fetching'), cliente)
    const onClick = estado.ultimo?.accion?.onClick
    expect(onClick).toBeTypeOf('function')
    onClick?.()
    await new Promise((resolver) => setTimeout(resolver, 0))
    expect(obtener).not.toHaveBeenCalled()
    expect(cliente.getQueryState(claveDetalle('5'))?.fetchStatus).toBe('fetching')
  })

  it('con la consulta quieta, Reintentar sí vuelve a pedir el detalle', async () => {
    pintar('5', sembrarError)
    const onClick = estado.ultimo?.accion?.onClick
    expect(onClick).toBeTypeOf('function')
    onClick?.()
    await vi.waitFor(() => expect(obtener).toHaveBeenCalledTimes(1))
  })

  it('las dos pantallas vacías llevan la etiqueta noindex (y el contenido normal no)', () => {
    expect(pintar('5', sembrarError)).toContain('noindex, follow')
    expect(pintar('5', (cliente) => { cliente.setQueryData(claveDetalle('5'), null) })).toContain('noindex, follow')
    expect(pintar('5', sembrarContenido)).not.toContain('noindex')
  })
})

describe('ContenidoPage: zonas de toque y letra pequeña', () => {
  const botones = (html: string) => html.match(/<button\b[^>]*>[\s\S]*?<\/button>/g) ?? []
  const botonCon = (html: string, pieza: string) => botones(html).find((b) => b.includes(pieza))

  it('Seguir, Guardar y Compartir miden al menos 44 px de alto', () => {
    const html = pintar('5', sembrarContenido)
    for (const texto of [i18n.t('navegacionV2.contenido.seguir'), i18n.t('navegacionV2.contenido.guardar'), i18n.t('navegacionV2.contenido.compartir')]) {
      const boton = botonCon(html, `>${texto}</button>`)
      expect(boton, texto).toBeDefined()
      expect(boton).toContain('min-h-[44px]')
    }
  })

  it('el botón «+» pasa de 40 a al menos 44 px', () => {
    const html = pintar('5', sembrarContenido)
    const boton = botonCon(html, '<span aria-hidden="true">+</span></button>')
    expect(boton).toBeDefined()
    expect(boton).toContain('size-11')
    expect(boton).not.toContain('size-10')
  })

  it('el texto de IVA deja de ser 11 px', () => {
    const html = pintar('5', sembrarContenido)
    const iva = i18n.t('navegacionV2.contenido.ivaIncluido').replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    const clase = html.match(new RegExp(`<span class="([^"]*)">[^<]*${iva}</span>`))?.[1]
    expect(clase).toBeDefined()
    expect(clase).toContain('text-[12px]')
    expect(clase).not.toContain('text-[11px]')
    expect(html).not.toContain('text-[11px]')
  })
})
