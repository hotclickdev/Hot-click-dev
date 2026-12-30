// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest'
import { act, createElement, Fragment, useState, type ReactElement } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import esJson from '@/i18n/locales/es.json'
import enJson from '@/i18n/locales/en.json'
import ptJson from '@/i18n/locales/pt.json'
import { authService } from '@/services/authService'
import CompletaTuNegocio, { crearBusquedaNegocios, decidirFaseMembresias, FaseError } from './CompletaTuNegocio'

// Zustand simulado como en avisoRechazo.test.ts (sin estado real).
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
vi.mock('@/services/authService', () => ({
  authService: { misNegocios: vi.fn(), cambiarNegocio: vi.fn() },
}))

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

const html = (el: ReturnType<typeof createElement>) => renderToStaticMarkup(createElement(MemoryRouter, null, el))

function diferida<T>() {
  let resolver!: (v: T) => void
  let rechazar!: (e: unknown) => void
  const promesa = new Promise<T>((res, rej) => { resolver = res; rechazar = rej })
  return { promesa, resolver, rechazar }
}

/** Monta el panel en jsdom: asistentes para leer el HTML, hacer clic y desmontar. */
async function montar(el: ReactElement) {
  const contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  let raiz!: Root
  await act(async () => { raiz = createRoot(contenedor); raiz.render(createElement(MemoryRouter, null, el)) })
  return {
    contenedor,
    html: () => contenedor.innerHTML,
    click: async (selector: string) => {
      const objetivo = contenedor.querySelector(selector)
      if (!(objetivo instanceof HTMLButtonElement)) throw new Error(`sin botón: ${selector}`)
      await act(async () => { objetivo.click() })
    },
    desmontar: async () => {
      await act(async () => { raiz.unmount() })
      contenedor.remove()
    },
  }
}

/** Re-render forzado del panel: la guarda de la consulta debe sobrevivir a los dibujos nuevos. */
function EnvoltorioConRerender() {
  const [, setN] = useState(0)
  return createElement(
    Fragment, null,
    createElement('button', { type: 'button', id: 'fuerza-render', onClick: () => setN((n) => n + 1) }),
    createElement(CompletaTuNegocio),
  )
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

  it('montado con la red caída el panel entra en fase de error y nunca ofrece registrar negocio', async () => {
    await i18n.changeLanguage('es')
    vi.mocked(authService.misNegocios).mockRejectedValueOnce(new Error('red caída'))
    const panel = await montar(createElement(CompletaTuNegocio))
    expect(authService.misNegocios).toHaveBeenCalledTimes(1)
    expect(panel.html()).toContain('role="alert"')
    expect(panel.html()).toContain('Reintentar')
    expect(panel.html()).not.toContain('/registrar-negocio')

    vi.mocked(authService.misNegocios).mockResolvedValueOnce({ data: [{ id: 7 }] } as never)
    vi.mocked(authService.cambiarNegocio).mockResolvedValueOnce({ data: { empresaId: 7 } } as never)
    await panel.click('button')
    await act(async () => {})
    expect(authService.misNegocios).toHaveBeenCalledTimes(2)
    expect(panel.html()).not.toContain('role="alert"')
    expect(panel.html()).not.toContain('/registrar-negocio')
    expect(authService.cambiarNegocio).toHaveBeenCalledWith(7)
    await panel.desmontar()
  })

  it('re-dibujar el panel durante la consulta no lanza otra petición', async () => {
    vi.mocked(authService.misNegocios).mockReset()
    vi.mocked(authService.cambiarNegocio).mockReset()
    const pendiente = diferida<{ data: unknown }>()
    vi.mocked(authService.misNegocios).mockReturnValue(pendiente.promesa as never)
    vi.mocked(authService.cambiarNegocio).mockResolvedValue({ data: { empresaId: 7 } } as never)
    const panel = await montar(createElement(EnvoltorioConRerender))
    expect(authService.misNegocios).toHaveBeenCalledTimes(1)
    await panel.click('#fuerza-render')
    await panel.click('#fuerza-render')
    pendiente.resolver({ data: [{ id: 7 }] })
    await act(async () => {})
    expect(authService.misNegocios).toHaveBeenCalledTimes(1)
    expect(panel.html()).not.toContain('/registrar-negocio')
    await panel.desmontar()
  })

  it('los textos common.error y common.retry existen en es, en y pt', () => {
    // El fallback manda a español aunque la clave falte en en/pt; se validan los JSON de cada idioma.
    const jsonPorIdioma: Record<string, unknown> = { es: esJson, en: enJson, pt: ptJson }
    for (const lng of ['es', 'en', 'pt'] as const) {
      const raiz = jsonPorIdioma[lng] as Record<string, Record<string, unknown> | undefined> | undefined
      for (const k of ['error', 'retry']) {
        expect(raiz?.common?.[k], `${lng}: falta common.${k}`).toBeTypeOf('string')
        expect(String(raiz?.common?.[k]).length).toBeGreaterThan(3)
      }
    }
  })
})
