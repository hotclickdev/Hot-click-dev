import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

/**
 * Las cuatro puertas leen la sesión con selector: cada redibujo de la sesión ya no
 * redibuja la pantalla entera si el dato que usa no cambió. Aquí se comprueba, con
 * SSR, que cada pantalla solo suscriba los datos que usa (nunca `useAuthStore()`
 * sin selector) y que las redirecciones sigan siendo las mismas.
 */

// Se rastrea qué claves del estado lee cada selector (y si alguien llama sin selector).
const traza = vi.hoisted(() => {
  const claves = new Set<string>()
  let estado: Record<string, unknown> = {}
  let sinSelector = false
  return {
    claves,
    get estado() {
      return estado
    },
    set estado(valor: Record<string, unknown>) {
      estado = valor
    },
    get sinSelector() {
      return sinSelector
    },
    marcarSinSelector() {
      sinSelector = true
    },
    reset() {
      claves.clear()
      sinSelector = false
    },
  }
})

vi.mock('@/store/authStore', async () => {
  const { ADMIN_ROLES } = await import('@/utils/sistemaUser')
  const hook = (selector?: (s: Record<string, unknown>) => unknown) => {
    if (!selector) {
      traza.marcarSinSelector()
      return traza.estado
    }
    const proxy = new Proxy(traza.estado, {
      get(objeto, clave) {
        if (typeof clave === 'string') traza.claves.add(clave)
        return objeto[clave as string]
      },
    })
    return selector(proxy)
  }
  hook.getState = () => traza.estado
  return { default: hook, ADMIN_ROLES }
})

// El plan del tenant no toca el store de sesión en estas pruebas.
vi.mock('@/app/useTenantPlanListo', () => ({
  useTenantPlanListo: () => ({ planNombre: 'emprendedor', esperando: false }),
}))

vi.mock('@/components/ui/Toast', () => ({
  useToast: () => () => undefined,
}))

// `<Navigate>` dibuja su destino: así se verifica que las redirecciones sean las mismas.
vi.mock('react-router-dom', async (importOriginal) => {
  const real = await importOriginal<typeof import('react-router-dom')>()
  const Navigate = ({ to }: { to: string }) =>
    createElement('p', { 'data-destino': to }, `NAVEGA:${to}`)
  return { ...real, Navigate }
})

// Cromo pesado de las pantallas: no hace falta para comprobar la lectura de sesión.
vi.mock('@/layouts/AdminLayout', () => ({
  default: ({ children }: { children?: ReactNode }) => createElement('div', null, children),
}))
vi.mock('@/pages/plataforma/PlataformaShell', () => ({
  default: ({ children }: { children?: ReactNode }) => createElement('div', null, children),
}))
vi.mock('@/layouts/MainLayout', () => ({
  default: ({ titulo, children }: { titulo?: string; children?: ReactNode }) =>
    createElement('div', { 'data-titulo': titulo }, children),
}))

import PlataformaAcceso from './PlataformaAcceso'
import AdminRoleSwitch from './AdminRoleSwitch'
import RegistrarNegocioPage from '@/pages/RegistrarNegocioPage'
import ServiciosHotPage from '@/pages/ServiciosHotPage'

/** JWT con `exp` válido para `isTokenAlive` (usa `atob`). */
function tokenVivo(): string {
  const trozo = (objeto: unknown) => Buffer.from(JSON.stringify(objeto)).toString('base64')
  return `${trozo({ alg: 'HS256' })}.${trozo({ exp: Math.floor(Date.now() / 1000) + 3600 })}.x`
}

const estadoBase = (extra: Record<string, unknown> = {}) => ({
  token: null,
  userRole: null,
  cuentaElevada: null,
  empresaId: null,
  userEmail: null,
  userName: null,
  ...extra,
})

function dibujar(ui: ReactNode, ruta: string) {
  return renderToStaticMarkup(
    createElement(
      QueryClientProvider,
      { client: new QueryClient() },
      createElement(MemoryRouter, { initialEntries: [ruta] }, ui),
    ),
  )
}

const expectConSelector = () => {
  expect(traza.sinSelector).toBe(false)
}

afterEach(() => {
  traza.reset()
})

describe('Las cuatro puertas leen la sesión con selector', () => {
  it('PlataformaAcceso: solo token, userRole y cuentaElevada', () => {
    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'ADMIN' })
    const out = dibujar(createElement(PlataformaAcceso), '/plataforma')
    expectConSelector()
    expect([...traza.claves].sort()).toEqual(['cuentaElevada', 'token', 'userRole'])
    // Staff de plataforma pasa: no hay redirección, solo el fallback del shell diferido.
    expect(out).toContain('Cargando…')
    expect(out).not.toContain('NAVEGA:')
  })

  it('PlataformaAcceso: sin sesión va a login; caja va a /caja; vendedor va a su panel', () => {
    traza.estado = estadoBase()
    expect(dibujar(createElement(PlataformaAcceso), '/plataforma')).toContain(
      'data-destino="/login?redirect=%2Fplataforma"',
    )
    expectConSelector()

    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'CAJERO' })
    expect(dibujar(createElement(PlataformaAcceso), '/plataforma')).toContain(
      'data-destino="/caja"',
    )
    expectConSelector()

    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'EMPRENDEDOR' })
    expect(dibujar(createElement(PlataformaAcceso), '/plataforma')).toContain(
      'data-destino="/emprendedor"',
    )
    expectConSelector()
  })

  it('AdminRoleSwitch: solo token, userRole y cuentaElevada', () => {
    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'ADMIN' })
    expect(dibujar(createElement(AdminRoleSwitch), '/admin')).toContain(
      'data-destino="/plataforma"',
    )
    expectConSelector()
    expect([...traza.claves].sort()).toEqual(['cuentaElevada', 'token', 'userRole'])
  })

  it('AdminRoleSwitch: sin sesión va a login; caja en /admin va a /caja; vendedor a su prefijo', () => {
    traza.estado = estadoBase()
    expect(dibujar(createElement(AdminRoleSwitch), '/admin')).toContain(
      'data-destino="/login?redirect=%2Fadmin"',
    )
    expectConSelector()

    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'CAJERO' })
    expect(dibujar(createElement(AdminRoleSwitch), '/admin/pos/productos')).toContain(
      'data-destino="/caja/productos"',
    )
    expectConSelector()

    traza.estado = estadoBase({ token: tokenVivo(), userRole: 'EMPRENDEDOR' })
    expect(dibujar(createElement(AdminRoleSwitch), '/admin/productos')).toContain(
      'data-destino="/emprendedor/productos"',
    )
    expectConSelector()
  })

  it('RegistrarNegocioPage: solo userEmail y userName; el comprador se queda', () => {
    traza.estado = estadoBase({ userRole: 'USUARIO_FINAL', userName: 'Ana Pérez' })
    const out = dibujar(createElement(RegistrarNegocioPage), '/registrar-negocio')
    expectConSelector()
    // login, userRole y empresaId ya se leían con selector; userEmail y userName ahora también.
    expect([...traza.claves].sort()).toEqual([
      'empresaId',
      'login',
      'userEmail',
      'userName',
      'userRole',
    ])
    expect(out).toContain('Hola, Ana')
    expect(out).toContain('<form')
    expect(out).not.toContain('NAVEGA:')
  })

  it('RegistrarNegocioPage: vendedor con negocio sigue a su panel', () => {
    traza.estado = estadoBase({ userRole: 'EMPRENDEDOR', empresaId: 5 })
    expect(dibujar(createElement(RegistrarNegocioPage), '/registrar-negocio')).toContain(
      'data-destino="/emprendedor"',
    )
    expectConSelector()
  })

  it('ServiciosHotPage: solo token; sin sesión no dispara sus consultas', () => {
    traza.estado = estadoBase()
    const out = dibujar(createElement(ServiciosHotPage), '/servicios')
    expectConSelector()
    expect([...traza.claves]).toEqual(['token'])
    expect(out).toContain('data-titulo="Servicios HOT"')
    expect(out).not.toContain('NAVEGA:')
  })
})
