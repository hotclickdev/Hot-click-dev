import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { Route, Routes, StaticRouter } from 'react-router-dom'
import { HelmetProvider } from 'react-helmet-async'
import { I18nextProvider } from 'react-i18next'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import { ToastProvider } from '@/components/ui/Toast'
import ContenidoPage from '../ContenidoPage'

const migas = vi.hoisted(() => vi.fn())
vi.mock('@/components/comprador/header/migasContexto', () => ({ usePublicarMigas: migas }))
vi.mock('@/layouts/MainLayout', () => ({ default: ({ children }: { children: ReactNode }) => children }))
vi.mock('@/components/comprador/useAgregarConHoja', () => ({ useAgregarConHoja: () => () => undefined }))

const fuente = readFileSync(resolve(__dirname, '../ContenidoPage.tsx'), 'utf8')
const claveDetalle = (id: string) => ['contenido-publico', 'detalle', id] as const

function pintar(id: string, sembrar?: (cliente: QueryClient) => void): string {
  const cliente = new QueryClient()
  sembrar?.(cliente)
  return renderToStaticMarkup(
    createElement(HelmetProvider, null,
      createElement(QueryClientProvider, { client: cliente },
        createElement(I18nextProvider, { i18n },
          createElement(StaticRouter, { location: `/contenido/${id}` }, createElement(ToastProvider, null,
            createElement(Routes, null,
              createElement(Route, { path: '/contenido/:id', element: createElement(ContenidoPage) }))))))),
  )
}

function sembrarError(cliente: QueryClient) {
  const consulta = cliente.getQueryCache().build(cliente, { queryKey: claveDetalle('5') })
  consulta.setState({
    data: undefined, dataUpdateCount: 0, dataUpdatedAt: 0,
    error: new Error('fallo de red'), errorUpdateCount: 1, errorUpdatedAt: 1,
    fetchFailureCount: 0, fetchFailureReason: null, fetchMeta: null, isInvalidated: false,
    status: 'error', fetchStatus: 'idle',
  })
}

afterEach(() => migas.mockClear())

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
  it('la consulta no vuelve a pedir sola (sin reintento automático ni al enfocar la ventana)', () => {
    expect(fuente).toContain('retry: false')
    expect(fuente).toContain('refetchOnWindowFocus: false')
  })

  it('mientras hay un reintento en curso, el botón no lanza otra consulta', () => {
    expect(fuente).toMatch(/if \(!q\.isFetching\) void q\.refetch\(\)/)
  })

  it('las dos pantallas vacías llevan la etiqueta noindex', () => {
    expect(fuente.match(/noindex/g) ?? []).toHaveLength(2)
  })
})

describe('ContenidoPage: zonas de toque y letra pequeña', () => {
  it('Seguir, Guardar y Compartir miden al menos 44 px de alto', () => {
    expect((fuente.match(/min-h-\[44px\]/g) ?? []).length).toBeGreaterThanOrEqual(2)
  })

  it('el botón «+» pasa de 40 a al menos 44 px', () => {
    expect(fuente).toContain('size-11')
    expect(fuente).not.toContain('size-10')
  })

  it('el texto de IVA deja de ser 11 px', () => {
    expect(fuente).not.toContain('text-[11px]')
  })
})
