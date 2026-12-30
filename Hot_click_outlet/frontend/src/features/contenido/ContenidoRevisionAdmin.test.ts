import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { InfiniteData } from '@tanstack/react-query'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import type { ColaContenido, ContenidoEnRevision } from '@/services/contenidoService'
import ContenidoRevisionAdmin from './ContenidoRevisionAdmin'

const CLAVE_COLA = ['contenido', 'admin', 'EN_REVISION']

function item(id: number): ContenidoEnRevision {
  return { contenido: { titulo: `T${id}`, tipo: 'DETRAS', empresaId: 1, intro: 'I', id, pasos: [], imagenes: [], videoUrl: null }, videoRevisionUrl: null, posterRevisionUrl: null } as unknown as ContenidoEnRevision
}

function pagina(de: number, hasta: number, total: number): ColaContenido {
  return {
    total,
    conteos: {},
    items: Array.from({ length: hasta - de + 1 }, (_, i) => item(de + i)),
  }
}

async function renderAdmin(paginas: ColaContenido[]): Promise<string> {
  await i18n.changeLanguage('es')
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const datos: InfiniteData<ColaContenido> = { pages: paginas, pageParams: paginas.map((_, i) => i) }
  cliente.setQueryData(CLAVE_COLA, datos)
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente },
      createElement(I18nextProvider, { i18n }, createElement(ContenidoRevisionAdmin))),
  )
}

describe('ContenidoRevisionAdmin', () => {
  it('muestra las tarjetas, el conteo y el «Ver más» cuando falta por cargar', async () => {
    const html = await renderAdmin([pagina(1, 50, 73)])
    expect(html).toContain('>T1</h3>')
    expect(html).toContain('>T50</h3>')
    expect(html).toContain('50 / 73')
    expect(html).toContain('Ver más')
  })

  it('con el total cargado no ofrece «Ver más»', async () => {
    const html = await renderAdmin([pagina(1, 50, 50)])
    expect(html).toContain('50 / 50')
    expect(html).not.toContain('Ver más')
  })

  it('no repite tarjetas si las páginas se traslapan', async () => {
    const paginaLlena = pagina(1, 50, 100)
    const html = await renderAdmin([paginaLlena, paginaLlena])
    expect(html.split('>T1</h3>')).toHaveLength(2)
    expect(html).toContain('50 / 100')
    expect(html).toContain('Ver más')
  })

  it('manda el total de la última página: si bajó, deja de ofrecer «Ver más»', async () => {
    const html = await renderAdmin([pagina(1, 50, 120), pagina(51, 100, 100)])
    expect(html).toContain('100 / 100')
    expect(html).not.toContain('Ver más')
  })

  it('una última página vacía no deja «Ver más» pidiendo en bucle', async () => {
    const html = await renderAdmin([pagina(1, 50, 73), pagina(1, 0, 73)])
    expect(html).not.toContain('Ver más')
  })

  it('cola vacía: muestra el texto vacío', async () => {
    const html = await renderAdmin([pagina(1, 0, 0)])
    expect(html).toContain('No hay contenido en revisión.')
  })

  it('los textos de la cola existen en los tres idiomas (incluido reintentar)', () => {
    for (const [lng, esperado] of [['es', 'Reintentar'], ['en', 'Try again'], ['pt', 'Tentar de novo']] as const) {
      expect(i18n.t('contenido.reintentar', { lng })).toBe(esperado)
      expect(i18n.t('contenido.admin.errorCarga', { lng })).not.toBe('contenido.admin.errorCarga')
      expect(i18n.t('contenido.admin.vacio', { lng })).not.toBe('contenido.admin.vacio')
    }
  })
})
