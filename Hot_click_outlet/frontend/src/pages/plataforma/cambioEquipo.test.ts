import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import type { InternalAxiosRequestConfig } from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', async (original) => ({
  ...(await original<typeof import('react-i18next')>()),
  useTranslation: () => ({ t: (k: string) => k }),
}))

import api from '@/services/api'
import { aplicarCambio, claveConfirmacion, invitacionCompleta, miembrosDe, motivoValido, type Miembro } from './equipoNegocio'
import { FilaMiembro } from './PanelEquipo'

const ana: Miembro = { id: '7', nombre: 'Ana', correo: 'ana@test.cr', rol: 'EDITOR' }
let pedidos: InternalAxiosRequestConfig[] = []

beforeEach(() => {
  pedidos = []
  api.defaults.adapter = (config) => {
    pedidos.push(config)
    return Promise.resolve({ status: 200, statusText: 'OK', headers: {}, config, data: { success: true, message: 'OK', data: null } })
  }
})
afterEach(() => { delete api.defaults.adapter })

function enviado() {
  const { method, url, data } = pedidos[0]
  return { method, url, body: JSON.parse(String(data)) as unknown }
}

describe('equipo de un negocio desde la consola', () => {
  it('lista los miembros con el dueño primero', () => {
    const lista = miembrosDe([
      { id: 7, nombre: 'Ana ', correo: 'ana@test.cr', rol: 'EDITOR' },
      { id: 3, nombre: 'Beto', correo: 'beto@test.cr', rol: 'PROPIETARIO' },
    ])
    expect(lista.map((m) => m.nombre)).toEqual(['Beto', 'Ana'])
  })

  it('el motivo es obligatorio, sin contar espacios', () => {
    expect(motivoValido('    a    ')).toBe(false)
    expect(motivoValido('Venta del negocio')).toBe(true)
    expect(motivoValido('x'.repeat(301))).toBe(false)
  })

  it('para invitar hacen falta nombre y correo válido', () => {
    expect(invitacionCompleta('Ana', 'ana@test')).toBe(false)
    expect(invitacionCompleta(' ', 'ana@test.cr')).toBe(false)
    expect(invitacionCompleta('Ana', 'ana@test.cr')).toBe(true)
  })

  it('hacer dueño a un miembro manda su id y el motivo', async () => {
    await aplicarCambio('5', { tipo: 'dueno', miembro: ana }, ' Venta del negocio ')
    expect(enviado()).toEqual({ method: 'put', url: '/admin/empresas/5/propietario', body: { usuarioId: 7, motivo: 'Venta del negocio' } })
  })

  it('invitar como dueño va al mismo endpoint, no al de miembros', async () => {
    const cambio = { tipo: 'invitar', nombre: 'Ana', correo: 'ana@test.cr', rol: 'PROPIETARIO' } as const
    await aplicarCambio('5', cambio, 'Venta del negocio')
    expect(enviado()).toEqual({
      method: 'put', url: '/admin/empresas/5/propietario', body: { nombre: 'Ana', correo: 'ana@test.cr', motivo: 'Venta del negocio' },
    })
    expect(claveConfirmacion(cambio)).toBe('equipoConsola.confirmar.invitarDueno')
  })

  it('cambiar el rol y quitar mandan el motivo', async () => {
    await aplicarCambio('5', { tipo: 'rol', miembro: ana, rol: 'CAJERO' }, 'Solo cobra')
    expect(enviado()).toEqual({ method: 'put', url: '/admin/empresas/5/equipo/7/rol', body: { rolEnEmpresa: 'CAJERO', motivo: 'Solo cobra' } })
    pedidos = []
    await aplicarCambio('5', { tipo: 'quitar', miembro: ana }, 'Ya no trabaja')
    expect(enviado()).toEqual({ method: 'delete', url: '/admin/empresas/5/equipo/7', body: { motivo: 'Ya no trabaja' } })
  })

  it('al dueño no se le ofrece cambiar el rol ni quitarlo; a los demás sí', () => {
    const fila = (miembro: Miembro) => renderToStaticMarkup(createElement(FilaMiembro, { miembro, onPedir: () => {} }))
    expect(fila({ ...ana, rol: 'PROPIETARIO' })).not.toContain('<button')
    const editor = fila(ana)
    expect(editor).toContain('equipoConsola.hacerDueno')
    expect(editor).toContain('equipoConsola.quitar')
    expect(editor).toContain('value="CAJERO"')
  })
})
