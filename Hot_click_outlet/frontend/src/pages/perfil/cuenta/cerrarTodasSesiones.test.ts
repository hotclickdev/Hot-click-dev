import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import api from '@/services/api'
import i18n from '@/i18n'
import { cerrarSesionEnTodos } from '@/services/cerrarSesion'
import { CLAVE_AVISO_SESION, guardarAvisoTodas, tomarAvisoOtroDispositivo, tomarAvisoTodas } from '@/utils/avisoSesionCerrada'
import CuentaSeguridad from './CuentaSeguridad'

/** Seguimiento de #780: botón «Cerrar sesión en todos los dispositivos» en Mi cuenta → Datos y seguridad. */

function memoria() {
  const m = new Map<string, string>()
  return {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => { m.set(k, v) },
    removeItem: (k: string) => { m.delete(k) },
  }
}

afterEach(() => {
  delete api.defaults.adapter
  void i18n.changeLanguage('es')
})

const props = {
  nombre: 'Ana', correo: 'ana@correo.test', telefono: null, twoFAActiva: false, puedeCambiar2FA: false,
  onCambiarContrasena: () => undefined, onCambiar2FA: () => undefined, onCerrarSesion: () => undefined,
}

describe('Cerrar sesión en todos los dispositivos', () => {
  it('el botón aparece en Datos y seguridad con su texto (es/en/pt)', async () => {
    await i18n.changeLanguage('es')
    const html = renderToStaticMarkup(createElement(CuentaSeguridad, { ...props, onCerrarTodas: () => Promise.resolve() }))
    expect(html).toContain('data-testid="cerrar-todas-sesiones"')
    expect(html).toContain('Cerrar sesión en todos los dispositivos')
    await i18n.changeLanguage('en')
    expect(renderToStaticMarkup(createElement(CuentaSeguridad, { ...props, onCerrarTodas: () => Promise.resolve() })))
      .toContain('Sign out of all devices')
    await i18n.changeLanguage('pt')
    expect(renderToStaticMarkup(createElement(CuentaSeguridad, { ...props, onCerrarTodas: () => Promise.resolve() })))
      .toContain('Sair de todos os dispositivos')
  })

  it('sin la acción no se pinta el botón', () => {
    expect(renderToStaticMarkup(createElement(CuentaSeguridad, props))).not.toContain('cerrar-todas-sesiones')
  })

  it('usa el diálogo propio de la app, no confirm() nativo', () => {
    const src = readFileSync(resolve(__dirname, 'CerrarTodasSesiones.tsx'), 'utf8')
    expect(src).toContain('ConfirmModal')
    expect(src).not.toMatch(/window\.confirm|\bconfirm\(/)
  })

  it('con el 204 del servidor: llama al endpoint con el Bearer, guarda el aviso, cierra local y va a /login', async () => {
    let pedido: InternalAxiosRequestConfig | undefined
    const adapter: AxiosAdapter = (config) => {
      pedido = config
      return Promise.resolve({ status: 204, statusText: 'No Content', data: '', headers: {}, config })
    }
    api.defaults.adapter = adapter
    const orden: string[] = []
    await cerrarSesionEnTodos({
      token: 'tok-actual',
      guardarAviso: () => orden.push('aviso'),
      cerrarLocal: () => orden.push('local'),
      navegar: (d) => orden.push(`ir:${d}`),
    })
    expect(pedido?.method).toBe('post')
    expect(pedido?.url).toBe('/auth/cerrar-todas-sesiones')
    expect(String(pedido?.headers?.Authorization)).toBe('Bearer tok-actual')
    expect(orden).toEqual(['aviso', 'local', 'ir:/login'])
  })

  it('si el servidor falla no cierra la sesión local ni navega', async () => {
    api.defaults.adapter = (config) => Promise.reject(Object.assign(new Error('500'), {
      config, response: { status: 500, data: { success: false }, headers: {}, config, statusText: 'ERR' },
    }))
    const cerrarLocal = vi.fn()
    const navegar = vi.fn()
    await expect(cerrarSesionEnTodos({ token: 't', guardarAviso: vi.fn(), cerrarLocal, navegar })).rejects.toBeTruthy()
    expect(cerrarLocal).not.toHaveBeenCalled()
    expect(navegar).not.toHaveBeenCalled()
  })

  it('el aviso de login es de un solo uso y no se confunde con el de otro dispositivo', () => {
    const s = memoria()
    guardarAvisoTodas(s)
    expect(s.getItem(CLAVE_AVISO_SESION)).toBe('SESION_TODAS_CERRADAS')
    expect(tomarAvisoOtroDispositivo(s)).toBe(false)
    expect(tomarAvisoTodas(s)).toBe(true)
    expect(tomarAvisoTodas(s)).toBe(false)
  })
})
