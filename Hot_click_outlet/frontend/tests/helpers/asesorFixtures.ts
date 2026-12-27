import type { Page, Route } from '@playwright/test'

export type PlanPrueba = 'EMPRENDEDOR' | 'PYME'
type Opciones = {
  plan?: PlanPrueba
  rolEquipo?: string
  uso?: Record<string, unknown>
  oscuro?: boolean
  /** Cuerpo SSE de cada pregunta, en orden; la última se repite. */
  chat?: string[]
  ruta?: string
}

const evento = (nombre: string, datos: unknown) => `event:${nombre}\ndata:${JSON.stringify(datos)}\n\n`
const FIN = evento('done', {})

export const SSE = {
  evento,
  texto: (text: string) => evento('delta', { text }) + FIN,
  completa: evento('paso', { texto: 'Revisando tu inventario…' })
    + evento('cifras', { cifras: [{ valor: '₡84.500', etiqueta: 'vendido hoy' }, { valor: '2', etiqueta: 'pedidos sin atender' }, { valor: '3', etiqueta: 'por agotarse' }] })
    + evento('accion', { tipo: 'abrir_pantalla', pantalla: 'productos', etiqueta: 'Abrir Mis productos', filtro: 'agotandose' })
    + evento('delta', { text: 'Tenés **3 productos** bajo el mínimo: Café 500 g (2), Taza azul (1) y Filtro (0).' }) + FIN,
  larga: evento('delta', { text: `${'El café molido se vende casi todos los días y te dura unos cuatro días más. '.repeat(8)}Este es el final.` }) + FIN,
  tema: evento('tema', { veredicto: 'FUERA', bloqueado: false }) + evento('delta', { text: 'De eso no te puedo ayudar, yo solo trabajo con HotClick y tu negocio.' }) + FIN,
  error: evento('error', { error: 'Hot no puede responder ahora. Tu consulta no se gastó.' }),
}

function jwtSinFirmar() {
  const enc = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' })}.x`
}

/** Entra al panel con el servidor simulado. Devuelve lo que la página pidió a la API. */
export async function entrarPanel(page: Page, o: Opciones = {}) {
  const plan = o.plan ?? 'PYME'
  const pedidas: string[] = []
  const preguntas: string[] = []
  const tickets: { titulo: string; descripcion: string }[] = []
  const uso = o.uso ?? { habilitado: true, limite: 80, llamadas: 3 }
  const chat = o.chat ?? [SSE.completa]

  await page.route('**/api/**', async (route: Route) => {
    const peticion = route.request()
    const ruta = new URL(peticion.url()).pathname
    // Vite sirve módulos cuyo camino también contiene «/api».
    if (!ruta.startsWith('/api/')) { await route.continue(); return }
    pedidas.push(ruta)
    const json = (data: unknown) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
    if (ruta.endsWith('/ai/chat')) {
      preguntas.push((peticion.postDataJSON() as { message: string }).message)
      await route.fulfill({ status: 200, contentType: 'text/event-stream', body: chat[Math.min(preguntas.length, chat.length) - 1] })
    } else if (ruta.endsWith('/ai/uso')) await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(uso) })
    else if (ruta.endsWith('/soporte/tickets')) {
      tickets.push(peticion.postDataJSON() as { titulo: string; descripcion: string })
      await json({ id: 1284, estado: 'ABIERTO' })
    } else if (ruta.includes('/tenant/info')) await json({ planNombre: plan, features: {} })
    else await json([])
  })

  await page.addInitScript(({ auth, oscuro }) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    for (const k of ['hc-admin-tour-v4-done', 'hc-mm-v1-off', 'hc-mm-v1-welcome-done']) localStorage.setItem(k, '1')
    if (oscuro) localStorage.setItem('hotclick-ui', JSON.stringify({ state: { theme: 'dark', language: 'es' }, version: 0 }))
  }, {
    oscuro: o.oscuro === true,
    auth: {
      state: {
        token: jwtSinFirmar(), refreshToken: null, userId: 1, userEmail: 'vendedor@example.com', userRole: 'EMPRENDEDOR', userName: 'Marta',
        empresaId: 1, empresaSlug: 'demo', empresaNombre: 'Café Demo', permissions: [], roles: ['EMPRENDEDOR'], rolEquipo: o.rolEquipo ?? null,
      },
      version: 0,
    },
  })
  await page.goto(o.ruta ?? (plan === 'PYME' ? '/pyme' : '/emprendedor'), { waitUntil: 'domcontentloaded' })
  return { pedidas, preguntas, tickets }
}
