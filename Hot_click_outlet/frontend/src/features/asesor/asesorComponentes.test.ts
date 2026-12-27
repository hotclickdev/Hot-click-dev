import { createElement, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import '@/i18n'
import es from '@/i18n/locales/es.json'
import { ToastProvider } from '@/components/ui/Toast'
import { PLAN_EMPRENDEDOR, PLAN_PYME } from '@/prototipo/compartido/plan'
import { SellerPlanProvider } from '@/prototipo/compartido/SellerPlanContext'
import SellerSidebar from '@/prototipo/compartido/SellerSidebar'
import EmprendedorSidebar from '@/prototipo/emprendedor/EmprendedorSidebar'
import AsesorConversacion from './AsesorConversacion'
import AsesorMensaje from './AsesorMensaje'
import AsesorMontaje from './AsesorMontaje'
import AsesorPregunta from './AsesorPregunta'
import AsesorSoporte from './AsesorSoporte'
import type { MensajeAsesor } from './asesorStore'

// zustand en SSR lee el estado inicial, así que se simulan los stores.
const auth = vi.hoisted(() => ({
  capacidades: null as string[] | null, rolEquipo: null as string | null, userName: 'Marta Solano', userRole: 'EMPRENDEDOR',
  token: null, userId: 1, empresaId: 1, empresaNombre: 'Café Demo',
}))
vi.mock('@/store/authStore', () => ({
  default: Object.assign((sel: (s: typeof auth) => unknown) => sel(auth), { getState: () => auth }),
}))
const asesor = vi.hoisted(() => ({ estado: {} as Record<string, unknown> }))
vi.mock('./asesorStore', () => ({ default: (sel: (s: Record<string, unknown>) => unknown) => sel(asesor.estado) }))

const nada = () => {}
const BASE = {
  abierto: false, clave: '1:1', cargado: true, cargando: false, mensajes: [], borrador: '', enviando: false, paso: '', uso: null,
  soporteAbierto: false, resumenSoporte: '', abrir: nada, cerrar: nada, asegurarSesion: nada, cargarInicio: nada, setBorrador: nada,
  enviar: nada, reintentar: nada, parar: nada, terminarEscritura: nada, noAyudo: nada, cerrarSoporte: nada, setResumenSoporte: nada, casoCreado: nada,
}
const T = es.asesor

function render(el: ReactElement, estado: Record<string, unknown> = {}) {
  asesor.estado = { ...BASE, ...estado }
  return renderToStaticMarkup(createElement(QueryClientProvider, { client: new QueryClient() },
    createElement(ToastProvider, null, createElement(MemoryRouter, { initialEntries: ['/pyme/pedidos'] },
      createElement(SellerPlanProvider, { plan: PLAN_PYME, children: el })))))
}
const mensaje = (m: Partial<MensajeAsesor>, ultimo = true) => render(createElement(AsesorMensaje, {
  mensaje: { id: 1, rol: 'assistant', texto: 'Hola', tipo: 'normal', ...m }, plan: PLAN_PYME, ultimo,
}))

beforeEach(() => {
  vi.stubEnv('VITE_FF_ASESOR', 'true')
  vi.stubGlobal('matchMedia', () => ({ matches: false, addEventListener: nada, removeEventListener: nada }))
  vi.stubGlobal('document', { documentElement: { classList: { contains: () => false } } })
  auth.capacidades = null
  auth.rolEquipo = null
})
afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals() })

describe('entrada al Asesor', () => {
  const vistas = () => [
    render(createElement(SellerSidebar)),
    render(createElement(EmprendedorSidebar)),
    render(createElement(AsesorMontaje, { plan: PLAN_PYME, conNav: true })),
  ]

  it('el dueño la tiene en los dos menús laterales y en el botón flotante de móvil', () => {
    const [seller, emprendedor, flotante] = vistas()
    for (const html of [seller, emprendedor]) expect(html).toMatch(/<button[^>]*aria-haspopup="dialog"[^>]*>.*?Asesor/)
    expect(seller.indexOf('Asesor')).toBeLessThan(seller.indexOf('Reportes'))
    expect(flotante).toContain('md:hidden')
    expect(flotante).toContain('min-h-11')
  })

  it('con el interruptor apagado no se dibuja nada', () => {
    for (const valor of ['', 'false', '1', 'TRUE']) {
      vi.stubEnv('VITE_FF_ASESOR', valor)
      const [seller, emprendedor, flotante] = vistas()
      expect(seller).not.toContain('Asesor')
      expect(emprendedor).not.toContain('Asesor')
      expect(flotante).not.toMatch(/Asesor|<button/)
    }
  })

  it('un empleado no la ve, por rol o por capacidades', () => {
    auth.rolEquipo = 'EDITOR'
    for (const html of vistas()) expect(html).not.toContain('Asesor')
    auth.rolEquipo = null
    auth.capacidades = ['pos', 'pedidos', 'productos']
    for (const html of vistas()) expect(html).not.toContain('Asesor')
  })
})

describe('AsesorConversacion', () => {
  const conversacion = (estado: Record<string, unknown> = {}) => render(createElement(AsesorConversacion, { plan: PLAN_PYME }), estado)

  it('vacío: saluda por el nombre de pila y ofrece tres preguntas', () => {
    const html = conversacion()
    expect(html).toContain('Hola, Marta. Soy Hot')
    expect(html).not.toContain('Solano')
    for (const c of Object.values(T.chips)) expect(html).toContain(c.titulo)
  })

  it('cargando no muestra el saludo', () => {
    const html = conversacion({ cargando: true })
    expect(html).toContain(T.cargando)
    expect(html).not.toContain('Hola, Marta')
  })

  it('pensando: muestra el paso del servidor, o el texto general si no hay', () => {
    const mensajes = [{ id: 1, rol: 'user', texto: 'Hola', tipo: 'normal' }]
    expect(conversacion({ enviando: true, mensajes, paso: 'Revisando tu inventario…' })).toContain('Revisando tu inventario…')
    expect(conversacion({ enviando: true, mensajes })).toContain(T.pensando)
  })

  it('mientras se escribe, el lector de pantalla solo oye que está revisando; al terminar, la respuesta', () => {
    const estado = { mensajes: [{ id: 1, rol: 'assistant', texto: 'Te quedan **2**.', tipo: 'normal', escribiendo: true }] }
    const anuncio = (html: string) => html.match(/role="status" aria-live="polite">(.*?)<\/p>/)?.[1]
    expect(anuncio(conversacion({ ...estado, enviando: true }))).toBe(T.pensando)
    expect(anuncio(conversacion(estado))).toBe('Te quedan 2.')
    expect(conversacion(estado)).toContain('role="log" aria-live="off"')
  })
})

describe('AsesorMensaje', () => {
  it('respuesta larga: se ve lo corto y «Ver más»', () => {
    const html = mensaje({ texto: `${'Vendiste más que la semana anterior. '.repeat(15)}Final escondido.` })
    expect(html).toContain(T.verMas)
    expect(html).toContain('aria-expanded="false"')
    expect(html).not.toContain('Final escondido')
  })

  it('tarjetas con cifras', () => {
    const html = mensaje({ cifras: [{ valor: '₡84.500', etiqueta: 'vendido' }] })
    expect(html).toMatch(/<dt[^>]*>vendido<\/dt><dd[^>]*>₡84\.500<\/dd>/)
  })

  it('botones: solo pantallas de la lista blanca, con la ruta del plan', () => {
    const acciones = [{ pantalla: 'tienda', etiqueta: 'Abrir Tienda' }, { pantalla: '../admin', etiqueta: 'Malo' }, { pantalla: 'constructor', etiqueta: 'Raro' }]
    const html = mensaje({ acciones })
    expect(html).toContain('href="/pyme/apariencia"')
    expect(html).not.toMatch(/Malo|Raro/)
    expect(render(createElement(AsesorMensaje, {
      mensaje: { id: 1, rol: 'assistant', texto: 'x', tipo: 'normal', acciones: [{ pantalla: 'plan', etiqueta: 'Plan' }] }, plan: PLAN_EMPRENDEDOR, ultimo: true,
    }))).toContain('href="/emprendedor/plan"')
  })

  it('el texto de la IA no se interpreta como HTML', () => {
    expect(mensaje({ texto: '<img src=x onerror=alert(1)>' })).not.toContain('<img')
  })

  it('error: el texto del servidor o el del motivo, con Reintentar', () => {
    expect(mensaje({ tipo: 'error', texto: 'Hot no puede responder ahora.' })).toContain('Hot no puede responder ahora.')
    const html = mensaje({ tipo: 'error', texto: '', motivo: 'conexion' })
    expect(html).toContain(T.error.conexion)
    expect(html).toContain(T.reintentar)
    expect(html).toContain('role="alert"')
  })

  it('rechazo por tema: ofrece las sugerencias y no «No me ayudó»', () => {
    const html = mensaje({ tipo: 'tema', texto: 'De eso no te puedo ayudar.' })
    expect(html).toContain(T.chips.agota.titulo)
    expect(html).not.toContain(T.noAyudo)
    expect(mensaje({})).toContain(T.noAyudo)
    expect(mensaje({}, false)).not.toContain(T.noAyudo)
  })
})

describe('AsesorPregunta', () => {
  const pregunta = (estado: Record<string, unknown> = {}) => render(createElement(AsesorPregunta, { plan: PLAN_PYME, campoRef: { current: null } }), estado)

  it('campo con nombre accesible; enviando muestra «Parar»', () => {
    expect(pregunta()).toContain(`aria-label="${T.campo}"`)
    expect(pregunta({ enviando: true })).toContain(`aria-label="${T.parar}"`)
  })

  it('sin cupo: explica y lleva a los planes, sin campo', () => {
    const agotada = pregunta({ uso: { habilitado: true, limite: 80, llamadas: 80 } })
    expect(agotada).toContain(T.cuota.agotada)
    expect(agotada).toContain('href="/pyme/plan"')
    expect(agotada).not.toContain('<textarea')
    expect(pregunta({ uso: { habilitado: false, limite: 0 } })).toContain(T.cuota.sinPlan)
  })

  it('sin conexión: avisa, conserva lo escrito y no deja enviar', () => {
    vi.stubGlobal('navigator', { onLine: false })
    const html = pregunta({ borrador: 'Mi pregunta' })
    expect(html).toContain(T.sinConexion)
    expect(html).toContain('Mi pregunta</textarea>')
    expect(html).toMatch(/<button type="submit" disabled=""/)
  })
})

describe('AsesorSoporte', () => {
  const soporte = (resumenSoporte: string) => render(createElement(AsesorSoporte, { plan: PLAN_PYME }), { resumenSoporte })

  it('muestra exactamente lo que se envía, con Cancelar, Editar y Enviar', () => {
    const html = soporte('No abre mi factura')
    expect(html).toContain('[ASESOR] No abre mi factura')
    expect(html).toContain('Negocio: Café Demo · Rol: Dueño · Plan: Plan PYME · Pantalla: /pyme/pedidos')
    for (const b of [T.soporte.cancelar, T.soporte.editar, T.soporte.enviar]) expect(html).toContain(`>${b}</button>`)
  })

  it('avisa cuando ocultó un dato', () => {
    const html = soporte('Escribime a persona@example.com')
    expect(html).not.toContain('example.com')
    expect(html).toContain(T.soporte.ocultamos)
  })

  it('sin resumen arranca editando: no se puede enviar un caso vacío', () => {
    const html = soporte('')
    expect(html).toContain('<textarea')
    expect(html).not.toContain(`>${T.soporte.enviar}</button>`)
  })
})
