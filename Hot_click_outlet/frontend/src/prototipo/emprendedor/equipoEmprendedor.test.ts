import { readFileSync } from 'node:fs'
import { createElement, type ComponentType } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import '@/i18n'
import { ToastProvider } from '@/components/ui/Toast'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import EmprendedorSidebar from './EmprendedorSidebar'
import OpcionesPage from './pages/OpcionesPage'
import EquipoEmprendedorPage from './pages/EquipoEmprendedorPage'
import { PLAN_EMPRENDEDOR } from '../compartido/plan'
import { SellerPlanProvider } from '../compartido/SellerPlanContext'
import EquipoCompaneros from '../pyme/EquipoCompaneros'
import EquipoInvitaciones from '../pyme/EquipoInvitaciones'
import { segmentoEmprendedor } from './capacidadEmprendedor'

// zustand en SSR lee el estado inicial, así que se simula el store.
const auth = vi.hoisted(() => ({
  capacidades: null as string[] | null, userName: 'Ana', userRole: 'EMPRENDEDOR', token: null, empresaId: 1,
}))
vi.mock('@/store/authStore', () => {
  const store = Object.assign((sel: (s: typeof auth) => unknown) => sel(auth), { getState: () => auth })
  return { default: store }
})

const EMPLEADO = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar']
const RUTA_EQUIPO = 'href="/emprendedor/opciones/equipo"'

function render(comp: ComponentType) {
  return renderToStaticMarkup(createElement(QueryClientProvider, { client: new QueryClient() },
    createElement(ToastProvider, null, createElement(MemoryRouter, null, createElement(comp)))))
}

beforeEach(() => { auth.capacidades = null })

describe('Equipo en el panel Emprendedor', () => {
  it('el Dueño tiene Equipo en el menú lateral y en Opciones', () => {
    expect(render(EmprendedorSidebar)).toContain(RUTA_EQUIPO)
    expect(render(OpcionesPage)).toContain(RUTA_EQUIPO)
  })

  it('el Empleado no ve Equipo, Tu plan, Mi dinero ni Datos del negocio, y conserva la operación', () => {
    auth.capacidades = EMPLEADO
    for (const html of [render(EmprendedorSidebar), render(OpcionesPage)]) {
      for (const seg of ['equipo', 'plan', 'cobro', 'negocio']) {
        expect(html).not.toContain(`href="/emprendedor/opciones/${seg}"`)
      }
      expect(html).toContain('href="/emprendedor/opciones/bodegas"')
    }
  })

  it('segmentoEmprendedor resuelve las rutas anidadas en opciones/', () => {
    expect(segmentoEmprendedor('/emprendedor/opciones/cobro/nuevo')).toBe('cobro')
    expect(segmentoEmprendedor('/emprendedor/pedidos/3')).toBe('pedidos')
    expect(segmentoEmprendedor('/emprendedor/opciones')).toBe('opciones')
    expect(segmentoEmprendedor('/emprendedor')).toBe('')
  })

  it('la ruta existe y la pantalla usa los enlaces de /emprendedor', () => {
    const rutas = readFileSync(new URL('./EmprendedorRoutes.tsx', import.meta.url), 'utf8')
    expect(rutas).toContain('path="opciones/equipo"')
    const html = render(EquipoEmprendedorPage)
    expect(html).toContain('Mi Equipo')
    expect(html).toContain('+ Invitar miembro')
    expect(html).toContain('href="/emprendedor/opciones"')
  })
})

describe('Compañeros vistos por quien no gestiona el equipo', () => {
  it('muestra nombre y rol, sin correo ni acciones aunque vinieran en la fila', () => {
    const companeros = [{ nombre: 'Eva', rolEnEmpresa: 'CAJERO', correo: 'eva@example.com' }]
    const html = render(() => createElement(SellerPlanProvider, {
      plan: PLAN_EMPRENDEDOR, children: createElement(EquipoCompaneros, { companeros }),
    }))
    expect(html).toContain('Eva')
    expect(html).toContain('Empleado · solo caja')
    expect(html).not.toContain('eva@example.com')
    expect(html).not.toContain('<button')
  })
})

describe('Invitaciones pendientes', () => {
  it('cada una tiene reenviar y cancelar con nombre accesible y 44 px', () => {
    const invitaciones = [{ id: 7, nombre: 'Eva', correo: 'eva@example.com', rolEnEmpresa: 'CAJERO' }]
    const html = render(() => createElement(EquipoInvitaciones, { invitaciones, onCambio: () => {} }))
    const botones = html.match(/<button[^>]*>/g) ?? []
    expect(botones).toHaveLength(2)
    expect(botones[0]).toContain('aria-label="Reenviar la invitación a Eva"')
    expect(botones[1]).toContain('aria-label="Cancelar invitación de Eva"')
    for (const b of botones) expect(b).toContain('min-h-11')
  })

  it('equipoPanel tiene las mismas claves y variables en es, en y pt', () => {
    const aplanar = (o: object, pre = ''): string[] => Object.entries(o).flatMap(([k, v]) => (
      typeof v === 'string'
        ? [`${pre}${k}:${(v.match(/\{\{\w+\}\}/g) ?? []).sort((a, b) => a.localeCompare(b)).join()}`]
        : aplanar(v as object, `${pre}${k}.`)))
    expect(aplanar(en.equipoPanel)).toEqual(aplanar(es.equipoPanel))
    expect(aplanar(pt.equipoPanel)).toEqual(aplanar(es.equipoPanel))
  })
})
