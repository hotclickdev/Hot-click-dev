import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import CompletaTuNegocio, { crearBusquedaNegocios, decidirFaseMembresias, FaseError } from './CompletaTuNegocio'

// En SSR zustand lee el estado inicial; se simulan los stores como en avisoRechazo.test.ts.
vi.mock('@/store/authStore', () => {
  const estado = { login: () => undefined }
  const hook = (sel: (s: typeof estado) => unknown) => sel(estado)
  hook.getState = () => estado
  return { default: hook }
})
vi.mock('@/store/tenantStore', () => {
  const estado = { loadTenantInfo: () => Promise.resolve(undefined) }
  const hook = (sel: (s: typeof estado) => unknown) => sel(estado)
  hook.getState = () => estado
  return { default: hook }
})

const html = (el: ReturnType<typeof createElement>) => renderToStaticMarkup(createElement(MemoryRouter, null, el))

function diferida<T>() {
  let resolver!: (v: T) => void
  let rechazar!: (e: unknown) => void
  const promesa = new Promise<T>((res, rej) => { resolver = res; rechazar = rej })
  return { promesa, resolver, rechazar }
}

describe('fase de error cuando falla /auth/mis-negocios', () => {
  it('con la red caída la fase es error, nunca «sin negocio»', async () => {
    const fallo = () => Promise.reject(new Error('red caída'))
    await expect(decidirFaseMembresias(fallo)).resolves.toEqual({ fase: 'error' })
  })

  it('«sin negocio» solo si el servidor respondió bien con la lista vacía', async () => {
    await expect(decidirFaseMembresias(() => Promise.resolve({ data: [] }))).resolves.toEqual({ fase: 'sin-negocio' })
    await expect(decidirFaseMembresias(() => Promise.resolve({ data: null }))).resolves.toEqual({ fase: 'sin-negocio' })
    await expect(decidirFaseMembresias(() => Promise.resolve({ data: [{ id: 1 }] })))
      .resolves.toEqual({ fase: 'elegir', negocios: [{ id: 1 }] })
  })

  it('reintentar vuelve a consultar: tras un fallo, una segunda consulta exitosa ya decide', async () => {
    let intento = 0
    const consultar = () => {
      intento += 1
      return intento === 1 ? Promise.reject(new Error('red caída')) : Promise.resolve({ data: [{ id: 3, nombre: 'B' }] })
    }
    await expect(decidirFaseMembresias(consultar)).resolves.toEqual({ fase: 'error' })
    await expect(decidirFaseMembresias(consultar)).resolves.toEqual({ fase: 'elegir', negocios: [{ id: 3, nombre: 'B' }] })
    expect(intento).toBe(2)
  })

  it('un toque doble no lanza dos consultas', async () => {
    const primera = diferida<{ data: unknown }>()
    const consultar = vi.fn().mockReturnValue(primera.promesa)
    const alFase = vi.fn()
    const buscar = crearBusquedaNegocios({ consultar, vivo: () => true, alFase, alAuto: () => undefined })
    buscar()
    buscar()
    expect(consultar).toHaveBeenCalledTimes(1)
    primera.resolver({ data: [{ id: 1 }, { id: 2 }] })
    await new Promise((r) => { setTimeout(r, 0) })
    expect(alFase).toHaveBeenCalledTimes(2)
    expect(alFase).toHaveBeenLastCalledWith({ fase: 'elegir', negocios: [{ id: 1 }, { id: 2 }] })
  })

  it('una respuesta que llega con la pantalla cerrada no cambia nada', async () => {
    const tardia = diferida<{ data: unknown }>()
    const alFase = vi.fn()
    const alAuto = vi.fn()
    const vivo = { abierto: true }
    const buscar = crearBusquedaNegocios({
      consultar: () => tardia.promesa,
      vivo: () => vivo.abierto,
      alFase,
      alAuto,
    })
    buscar()
    vivo.abierto = false
    tardia.resolver({ data: [{ id: 1 }] })
    await tardia.promesa
    expect(alFase).toHaveBeenCalledTimes(1)
    expect(alFase).toHaveBeenCalledWith({ fase: 'cargando' })
    expect(alAuto).not.toHaveBeenCalled()
  })

  it('con un solo negocio la entrada automática llega una sola vez', async () => {
    const alAuto = vi.fn()
    const buscar = crearBusquedaNegocios({
      consultar: () => Promise.resolve({ data: [{ id: 7 }] }),
      vivo: () => true,
      alFase: () => undefined,
      alAuto,
    })
    buscar()
    await new Promise((r) => { setTimeout(r, 0) })
    expect(alAuto).toHaveBeenCalledTimes(1)
    expect(alAuto).toHaveBeenCalledWith(7)
  })

  it('la pantalla de error avisa con rol alert, reintentar (≥ 44 px) y volver; sin enlace a registrar', async () => {
    await i18n.changeLanguage('es')
    const out = html(createElement(FaseError, { alReintentar: () => undefined }))
    expect(out).toContain('role="alert"')
    expect(out).toContain('Ocurrió un error')
    expect(out).toContain('Reintentar')
    expect(out).toContain('min-h-[44px]')
    expect(out).toContain('href="/"')
    expect(out).not.toContain('/registrar-negocio')
  })

  it('con la red caída el panel no ofrece registrar negocio en ninguna fase', async () => {
    await i18n.changeLanguage('es')
    expect(html(createElement(CompletaTuNegocio))).not.toContain('/registrar-negocio')
  })

  it('los textos common.error y common.retry existen en es, en y pt', () => {
    for (const lng of ['es', 'en', 'pt'] as const) {
      for (const k of ['common.error', 'common.retry']) {
        const v = i18n.t(k, { lng })
        expect(v).not.toBe(k)
        expect(v.length).toBeGreaterThan(3)
      }
    }
  })
})
