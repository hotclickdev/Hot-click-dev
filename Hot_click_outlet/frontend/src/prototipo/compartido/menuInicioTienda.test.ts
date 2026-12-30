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

function items(puede: (s: string) => boolean = todos) {
  return gruposSeller(ruta, plan, 0, 'Contenido', puede, 'Inicio').flatMap((g) => g.items)
}

function html(pathname: string) {
  const grupos = gruposSeller(ruta, plan, 0, 'Contenido', todos, 'Inicio')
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
    const [primero] = items()
    expect(primero).toMatchObject({ to: '/pyme', etiqueta: 'Inicio', end: true })
  })
  it('Inicio queda activo solo en la raíz, no en subrutas', () => {
    expect(activos(html('/pyme'))).toEqual(['Inicio'])
    expect(activos(html('/pyme/pedidos'))).toEqual(['Pedidos'])
  })
  it('Inicio lo ven todos los roles aunque no tengan capacidades', () => {
    expect(items((s) => puedeSegmento([], s)).map((i) => i.etiqueta)).toContain('Inicio')
  })
})

describe('menú lateral del panel: Tienda unificada', () => {
  const tienda = (puede?: (s: string) => boolean) => items(puede).find((i) => i.etiqueta === 'Tienda')

  it('Tienda va a /apariencia (pantalla unificada) y sigue activa en /tienda', () => {
    expect(tienda()).toMatchObject({ to: '/pyme/apariencia', activoEn: ['/pyme/tienda'] })
    expect(activos(html('/pyme/apariencia'))).toEqual(['Tienda'])
    expect(activos(html('/pyme/tienda'))).toEqual(['Tienda'])
  })
  it('sin ser dueño (sin capacidad panel): se queda en /tienda', () => {
    expect(tienda((s) => puedeSegmento(['visibilidad'], s))).toMatchObject({ to: '/pyme/tienda' })
  })
  it('Datos del negocio y Perfil ya no son entradas del menú lateral', () => {
    const etiquetas = items().map((i) => i.etiqueta)
    expect(etiquetas).not.toContain('Datos de tu negocio')
    expect(etiquetas).not.toContain('Editar perfil')
    expect(items().some((i) => /\/(negocio|perfil)$/.test(i.to))).toBe(false)
  })
  it('itemActivo no confunde prefijos de texto', () => {
    expect(itemActivo('/pyme/tiendas', { to: '/pyme/apariencia', activoEn: ['/pyme/tienda'] })).toBe(false)
  })
})
