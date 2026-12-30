import { afterAll, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'
import type { Producto } from '@/types/producto'
import { interesesDeContenido } from './navV2Helpers'
import AvatarTienda from './AvatarTienda'
import { BannerTienda } from './BloquesProductos'

const aqui = dirname(fileURLToPath(import.meta.url))
const conCategoria = (id: number, categoriaNegocio: string | null) =>
  ({ id, titulo: `c${id}`, tienda: { slug: `t${id}`, nombre: `T${id}`, logoUrl: null, categoriaNegocio, estiloTienda: null } }) as ContenidoPublico

function html(nodo: ReturnType<typeof createElement>): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(MemoryRouter, null, nodo)))
}

describe('D-03: Explorar filtra por interés y empieza por «Detrás de cada negocio»', () => {
  it('intereses: solo los que tienen contenido, sin repetir y en orden', () => {
    const items = [conCategoria(1, 'Ropa'), conCategoria(2, 'Comida'), conCategoria(3, 'ropa'), conCategoria(4, null), conCategoria(5, '  ')]
    expect(interesesDeContenido(items)).toEqual(['Comida', 'Ropa'])
    expect(interesesDeContenido([])).toEqual([])
  })

  it('el filtro por interés manda `grupo` al servicio y la sección va antes que la tienda destacada', () => {
    const fuente = readFileSync(resolve(aqui, 'VistaExplorar.tsx'), 'utf8')
    expect(fuente).toMatch(/useContenidoLista\(\{ tipo: tipo \|\| undefined, grupo: grupo \|\| undefined/)
    expect(fuente.indexOf('<DetrasDeCadaNegocio />')).toBeLessThan(fuente.indexOf('<TiendaDestacada negocio'))
  })

  it('los dos filtros llevan rótulo, hay «Quitar filtros» y en PC es cuadrícula de 4', async () => {
    const fuente = readFileSync(resolve(aqui, 'VistaExplorar.tsx'), 'utf8')
    expect(fuente).toContain("rotulo={t('navegacionV2.explorar.porTipo')}")
    expect(fuente).toContain("rotulo={t('navegacionV2.explorar.porInteres')}")
    expect(fuente).toContain('onClick={quitarFiltros}')
    expect(fuente).toMatch(/lg:grid lg:grid-cols-4/)
    for (const [lng, tipo, interes, quitar] of [['es', 'Por tipo', 'Por interés', 'Quitar filtros'], ['en', 'By type', 'By interest', 'Clear filters'], ['pt', 'Por tipo', 'Por interesse', 'Limpar filtros']]) {
      await i18n.changeLanguage(lng)
      expect([i18n.t('navegacionV2.explorar.porTipo'), i18n.t('navegacionV2.explorar.porInteres'), i18n.t('navegacionV2.explorar.quitarFiltros')]).toEqual([tipo, interes, quitar])
    }
  })

  it('textos del filtro en es/en/pt', async () => {
    for (const [lng, todos] of [['es', 'Todos los intereses'], ['en', 'All interests'], ['pt', 'Todos os interesses']]) {
      await i18n.changeLanguage(lng)
      expect(i18n.t('navegacionV2.explorar.interesTodos')).toBe(todos)
    }
  })
})

describe('D-05: sin recuadros grises vacíos', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it('tienda sin logo: muestra la inicial, no un círculo gris', () => {
    const sinLogo = html(createElement(AvatarTienda, { nombre: 'café de la finca', logoUrl: null }))
    expect(sinLogo).toContain('>C</span>')
    expect(sinLogo).not.toContain('bg-hc-n-100')
    expect(html(createElement(AvatarTienda, { nombre: 'X', logoUrl: 'https://cdn.example/logo.png' }))).toContain('<img')
  })

  it('banner de tienda: los productos sin foto no dejan recuadros', async () => {
    await i18n.changeLanguage('es')
    const sinFoto = { id: 1, nombre: 'Sin foto' } as Producto
    const marcado = html(createElement(BannerTienda, { tienda: { nombre: 'Tienda', slug: 'tienda', productos: [sinFoto] } }))
    expect(marcado).toContain('Ver tienda')
    expect(marcado).not.toContain('bg-hc-n-100')
    expect(marcado).not.toContain('<ul')
  })

  it('ninguna miniatura de producto se dibuja sin foto', () => {
    for (const rel of ['BloquesProductos.tsx', '../../ContenidoPage.tsx']) {
      const fuente = readFileSync(resolve(aqui, rel), 'utf8')
      // Cada caja gris de miniatura está dentro de un `{foto && (` (o es una lista ya filtrada por foto).
      const cajas = fuente.split('\n').filter((l) => l.includes('bg-hc-n-100') && l.includes('<Link'))
      for (const linea of cajas) {
        const i = fuente.indexOf(linea)
        expect(fuente.slice(Math.max(0, i - 40), i)).toMatch(/\{foto && \(\s*$/)
      }
    }
  })
})
