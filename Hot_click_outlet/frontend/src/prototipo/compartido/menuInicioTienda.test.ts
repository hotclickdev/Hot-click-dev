import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import PrototipoSidebarNav from './PrototipoSidebarNav'
import { itemActivo } from './itemActivo'
import { gruposSeller } from './sellerGrupos'
import { PLAN_PYME } from './plan'
import { puedeSegmento } from '@/utils/capacidades'

const plan = PLAN_PYME
const ruta = (seg = '') => (seg ? `/pyme/${seg}` : '/pyme')
const todos = () => true

function items(aparienciaActiva: boolean, puede: (s: string) => boolean = todos) {
  return gruposSeller(ruta, plan, 0, 'Contenido', puede, 'Inicio', aparienciaActiva).flatMap((g) => g.items)
}

function html(pathname: string, aparienciaActiva: boolean) {
  const grupos = gruposSeller(ruta, plan, 0, 'Contenido', todos, 'Inicio', aparienciaActiva)
  return renderToStaticMarkup(
    createElement(MemoryRouter, { initialEntries: [pathname] }, createElement(PrototipoSidebarNav, { grupos, ariaLabel: 'nav' })),
  )
}

/** Etiquetas de los enlaces marcados con aria-current="page". */
function activos(markup: string): string[] {
  return [...markup.matchAll(/<a [^>]*aria-current="page"[^>]*>.*?<span[^>]*>([^<]*)<\/span>/g)].map((m) => m[1])
}

describe('menú lateral del panel: Inicio', () => {
  it('Inicio es el primer elemento y apunta a la raíz del panel', () => {
    const [primero] = items(false)
    expect(primero).toMatchObject({ to: '/pyme', etiqueta: 'Inicio', end: true })
  })
  it('Inicio queda activo solo en la raíz, no en subrutas', () => {
    expect(activos(html('/pyme', false))).toEqual(['Inicio'])
    expect(activos(html('/pyme/pedidos', false))).toEqual(['Pedidos'])
  })
  it('Inicio lo ven todos los roles aunque no tengan capacidades', () => {
    expect(items(false, (s) => puedeSegmento([], s)).map((i) => i.etiqueta)).toContain('Inicio')
  })
})

describe('menú lateral del panel: Tienda con la bandera de temas', () => {
  const tienda = (on: boolean, puede?: (s: string) => boolean) => items(on, puede).find((i) => i.etiqueta === 'Tienda')

  it('apagada: Tienda sigue yendo a /tienda', () => {
    expect(tienda(false)).toMatchObject({ to: '/pyme/tienda' })
    expect(tienda(false)?.activoEn).toBeUndefined()
  })
  it('encendida: Tienda va a /apariencia y sigue activa en /tienda', () => {
    expect(tienda(true)).toMatchObject({ to: '/pyme/apariencia', activoEn: ['/pyme/tienda'] })
    expect(activos(html('/pyme/apariencia', true))).toEqual(['Tienda'])
    expect(activos(html('/pyme/tienda', true))).toEqual(['Tienda'])
    expect(activos(html('/pyme/tienda', false))).toEqual(['Tienda'])
    expect(activos(html('/pyme/apariencia', false))).toEqual([])
  })
  it('encendida pero sin ser dueño (sin capacidad panel): se queda en /tienda', () => {
    expect(tienda(true, (s) => puedeSegmento(['visibilidad'], s))).toMatchObject({ to: '/pyme/tienda' })
  })
  it('itemActivo no confunde prefijos de texto', () => {
    expect(itemActivo('/pyme/tiendas', { to: '/pyme/apariencia', activoEn: ['/pyme/tienda'] })).toBe(false)
  })
})
