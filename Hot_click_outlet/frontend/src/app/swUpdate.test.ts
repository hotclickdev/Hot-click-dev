import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, vi } from 'vitest'
import { aplicarSwTrasLogin, crearLimitadorChequeo, ESPERA_MAX_INACTIVIDAD_MS, trasCargaInactiva, debeAplicarTrasLogin, debeAutoActualizar, marcarActualizacionEnEspera, VENTANA_ANTIBUCLE_MS, debeMostrarAvisoSw, INTERVALO_MIN_CHEQUEO_MS, posponerAvisoSw, POSPONER_AVISO_MS } from './swUpdate'

describe('SW · auto-actualización solo para visitantes sin sesión', () => {
  it('visitante sin sesión en rutas de vitrina: se actualiza solo', () => {
    for (const ruta of ['/', '/productos', '/productos/284', '/categorias', '/tienda/casa-luna-506', '/privacidad', '/envios', '/blog/algo']) {
      expect(debeAutoActualizar(ruta, false)).toBe(true)
    }
  })

  it('POS/caja y paneles de admin, emprendedor, Pyme y Negocio Plus: nunca se recargan solos (modo prompt)', () => {
    for (const ruta of ['/pos', '/pos/caja', '/admin', '/admin/pos', '/admin/productos', '/emprendedor', '/emprendedor/pos/caja', '/pyme/ventas', '/negocio-plus', '/negocio-plus/pos', '/caja', '/checkout/qr/abc']) {
      expect(debeAutoActualizar(ruta, false)).toBe(false)
      expect(debeAutoActualizar(ruta, true)).toBe(false)
    }
  })

  it('con sesión iniciada nunca se recarga solo, aunque esté en la vitrina', () => {
    expect(debeAutoActualizar('/', true)).toBe(false)
    expect(debeAutoActualizar('/productos', true)).toBe(false)
  })

  it('visitante con formulario o pago en curso: queda en prompt', () => {
    for (const ruta of [
      '/checkout', '/pago/exito', '/carrito', '/contacto', '/encargo/tok', '/cotizacion/tok', '/login', '/registro',
      '/recuperar-contrasena', '/recuperar-carrito', '/recuperar-carrito/tok-cart', '/sso-callback', '/sso-complete',
      '/equipo/invitacion', '/equipo/invitacion/tok-eq', '/repartidor', '/repartidor/tok-ruta',
      '/seguimiento', '/seguimiento/tok-ped', '/tienda-rapida', '/tienda-rapida/tok-inv',
      '/tienda/casa-luna/checkout', '/tienda/casa-luna/carrito',
    ]) {
      expect(debeAutoActualizar(ruta, false)).toBe(false)
    }
  })

  it('no interrumpe subrutas con parámetro de formularios públicos pero sí recarga inicio, catálogo y ficha', () => {
    expect(debeAutoActualizar('/tienda-rapida/token_demo_1234567890', false)).toBe(false)
    expect(debeAutoActualizar('/repartidor/token-reparto-99', false)).toBe(false)
    expect(debeAutoActualizar('/seguimiento/token-pedido-42', false)).toBe(false)
    expect(debeAutoActualizar('/', false)).toBe(true)
    expect(debeAutoActualizar('/productos', false)).toBe(true)
    expect(debeAutoActualizar('/categoria/tecnologia', false)).toBe(true)
    expect(debeAutoActualizar('/tienda/casa-luna-506/producto/284', false)).toBe(true)
  })

  it('no confunde prefijos parecidos ni se rompe con query o barra final', () => {
    expect(debeAutoActualizar('/posts', false)).toBe(true)
    expect(debeAutoActualizar('/administracion-publica', false)).toBe(true)
    expect(debeAutoActualizar('/admin/', false)).toBe(false)
    expect(debeAutoActualizar('/productos?search=sofa', false)).toBe(true)
  })
})

describe('SW · aviso «Hay una versión nueva» sin repetirse', () => {
  function memoria() {
    const m = new Map<string, string>()
    return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v) } }
  }

  it('«Ahora no» lo pospone 6 h; después vuelve a avisar', () => {
    const s = memoria()
    expect(debeMostrarAvisoSw(1_000, s)).toBe(true)
    posponerAvisoSw(1_000, s)
    expect(debeMostrarAvisoSw(1_000 + 60_000, s)).toBe(false)
    expect(debeMostrarAvisoSw(1_000 + POSPONER_AVISO_MS + 1, s)).toBe(true)
  })

  it('al volver a foco chequea como mucho cada 10 min', () => {
    const toca = crearLimitadorChequeo()
    expect(toca(INTERVALO_MIN_CHEQUEO_MS)).toBe(true)
    expect(toca(INTERVALO_MIN_CHEQUEO_MS + 5_000)).toBe(false)
    expect(toca(INTERVALO_MIN_CHEQUEO_MS * 2 + 1)).toBe(true)
  })
})

describe('aplicar SW tras login (regresión: con sesión el precache viejo nunca se actualizaba)', () => {
  const memoria = () => {
    const m = new Map<string, string>()
    return { getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, v) } }
  }

  it('debeAplicarTrasLogin: solo con versión en espera y fuera de la ventana anti-bucle', () => {
    expect(debeAplicarTrasLogin(false, null, 1000)).toBe(false)
    expect(debeAplicarTrasLogin(true, null, 1000)).toBe(true)
    expect(debeAplicarTrasLogin(true, '1000', 1000 + VENTANA_ANTIBUCLE_MS - 1)).toBe(false)
    expect(debeAplicarTrasLogin(true, '1000', 1000 + VENTANA_ANTIBUCLE_MS)).toBe(true)
  })

  it('aplica una sola vez (recargar=true) y no entra en bucle', () => {
    const store = memoria()
    const aplicar = vi.fn(() => Promise.resolve())
    marcarActualizacionEnEspera()
    expect(aplicarSwTrasLogin(5000, store, aplicar)).toBe(true)
    expect(aplicar).toHaveBeenCalledWith(true)
    marcarActualizacionEnEspera()
    expect(aplicarSwTrasLogin(6000, store, aplicar)).toBe(false)
    expect(aplicar).toHaveBeenCalledTimes(1)
  })

  it('sin versión en espera o sin storage no recarga', () => {
    const aplicar = vi.fn(() => Promise.resolve())
    marcarActualizacionEnEspera(false)
    expect(aplicarSwTrasLogin(1, memoria(), aplicar)).toBe(false)
    marcarActualizacionEnEspera()
    expect(aplicarSwTrasLogin(1, null, aplicar)).toBe(false)
    expect(aplicar).not.toHaveBeenCalled()
    marcarActualizacionEnEspera(false)
  })

  it('el login exitoso llama aplicarSwTrasLogin tras navegar y main.tsx marca la versión en espera', () => {
    const flujo = readFileSync(resolve(__dirname, '../pages/auth/useLoginFlow.ts'), 'utf8')
    expect(flujo).toMatch(/navigate\(destino, \{ replace: true \}\)\s*\n\s*setTimeout\(\(\) => \{ aplicarSwTrasLogin\(\) \}/)
    const main = readFileSync(resolve(__dirname, '../main.tsx'), 'utf8')
    expect(main).toContain('marcarActualizacionEnEspera()')
  })
})

describe('SW · registro después de la primera carga (F4-006)', () => {
  function ventana(readyState: DocumentReadyState, conIdle = true) {
    const oyentes: Array<() => void> = []
    const idle = vi.fn((cb: () => void) => { cb(); return 1 })
    const timeout = vi.fn((cb: () => void) => { cb() })
    return {
      oyentes, idle, timeout,
      win: {
        document: { readyState },
        addEventListener: (tipo: string, cb: () => void) => { if (tipo === 'load') oyentes.push(cb) },
        requestIdleCallback: conIdle ? idle : undefined,
        setTimeout: timeout,
      },
    }
  }

  it('con la página aún cargando espera a load y después a la inactividad, con tope', () => {
    const { win, oyentes, idle } = ventana('loading')
    const fn = vi.fn()
    trasCargaInactiva(fn, win)
    expect(fn).not.toHaveBeenCalled()
    expect(oyentes).toHaveLength(1)
    oyentes[0]()
    expect(idle).toHaveBeenCalledWith(fn, { timeout: ESPERA_MAX_INACTIVIDAD_MS })
    expect(fn).toHaveBeenCalledTimes(1)
  })

  it('si load ya pasó no espera un evento que no va a llegar', () => {
    const { win, oyentes } = ventana('complete')
    const fn = vi.fn()
    trasCargaInactiva(fn, win)
    expect(oyentes).toHaveLength(0)
    expect(fn).toHaveBeenCalledTimes(1)
  })

  it('sin requestIdleCallback (Safari) usa un timeout', () => {
    const { win, timeout } = ventana('complete', false)
    const fn = vi.fn()
    trasCargaInactiva(fn, win)
    expect(timeout).toHaveBeenCalled()
    expect(fn).toHaveBeenCalledTimes(1)
  })

  it('main.tsx registra el SW con trasCargaInactiva y conserva el aviso de versión nueva', () => {
    const main = readFileSync(resolve(__dirname, '../main.tsx'), 'utf8')
    expect(main).toContain('trasCargaInactiva(registrarServiceWorker)')
    expect(main).toContain('onNeedRefresh()')
  })
})
