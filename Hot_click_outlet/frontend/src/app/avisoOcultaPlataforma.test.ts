import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import type useTenantStoreReal from '@/store/tenantStore'
import { estadoCatalogo } from '@/pages/plataforma/textos'
import VendedorAvisos from './VendedorAvisos'
import { leerPerfilAviso } from './vendedorAvisosPerfil'

// En SSR zustand lee el estado inicial: se simula el store para pintar cada caso.
const tenant = vi.hoisted(() => ({
  estadoEmpresa: 'ACTIVO',
  visibilidadPublica: false,
  ocultaPorPlataforma: true,
  setEmpresaStatus: () => undefined,
}))
vi.mock('@/store/tenantStore', () => {
  const hook = (sel: (s: typeof tenant) => unknown) => sel(tenant)
  hook.getState = () => tenant
  return { default: hook }
})

const html = () => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(VendedorAvisos)))

beforeEach(async () => {
  Object.assign(tenant, { estadoEmpresa: 'ACTIVO', visibilidadPublica: false, ocultaPorPlataforma: true })
  await i18n.changeLanguage('es')
})
afterEach(async () => { await i18n.changeLanguage('es') })

describe('S-984-1: tienda oculta por la plataforma', () => {
  it('le explica al dueño que la ocultó HotClick, con soporte y sin mandarlo a Configuración', () => {
    const out = html()
    expect(out).toContain('data-testid="aviso-oculta-plataforma"')
    expect(out).toContain('HotClick ocultó tu tienda del catálogo')
    expect(out).toContain('Escribir a soporte')
    expect(out).not.toContain('Tu tienda está pausada en el catálogo')
    expect(out).not.toContain('Configuración')
  })

  it('si la pausó el dueño, sigue el aviso de siempre', () => {
    tenant.ocultaPorPlataforma = false
    const out = html()
    expect(out).toContain('Tu tienda está pausada en el catálogo')
    expect(out).not.toContain('aviso-oculta-plataforma')
  })

  it('con la tienda visible no muestra ningún aviso', () => {
    tenant.visibilidadPublica = true
    expect(html()).toBe('')
  })

  it.each([
    ['en', 'HotClick hid your store from the catalog'],
    ['pt', 'A HotClick ocultou sua loja do catálogo'],
  ])('tiene su texto en %s', async (idioma, titulo) => {
    await i18n.changeLanguage(idioma)
    expect(html()).toContain(titulo)
  })

  it('lee la marca del perfil; ausente cuenta como falsa', () => {
    expect(leerPerfilAviso({ id: 7, ocultaPorPlataforma: true })?.ocultaPorPlataforma).toBe(true)
    expect(leerPerfilAviso({ id: 7 })?.ocultaPorPlataforma).toBe(false)
  })

  it('el store conserva la marca si quien actualiza no la conoce, y la limpia al salir', async () => {
    const { default: store } = await vi.importActual<{ default: typeof useTenantStoreReal }>('@/store/tenantStore')
    store.getState().setEmpresaStatus({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false, ocultaPorPlataforma: true })
    store.getState().setEmpresaStatus({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false })
    expect(store.getState().ocultaPorPlataforma).toBe(true)
    store.getState().setEmpresaStatus({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false, ocultaPorPlataforma: false })
    expect(store.getState().ocultaPorPlataforma).toBe(false)
    store.getState().setEmpresaStatus({ ocultaPorPlataforma: true })
    store.getState().clear()
    expect(store.getState().ocultaPorPlataforma).toBe(false)
  })

  it('la ficha del administrador distingue quién la ocultó', () => {
    expect(estadoCatalogo({ visibilidadPublica: true }).texto).toBe('Visible')
    expect(estadoCatalogo({ visibilidadPublica: false, ocultaPorPlataforma: true })).toMatchObject({ texto: 'Oculto por HotClick', tono: 'alerta' })
    expect(estadoCatalogo({ visibilidadPublica: false }).texto).toBe('Oculto')
  })
})
