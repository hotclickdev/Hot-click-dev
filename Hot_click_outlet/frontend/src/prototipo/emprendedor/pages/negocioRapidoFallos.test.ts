// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, act } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, Fragment, StrictMode } from 'react'
import { MemoryRouter } from 'react-router-dom'

const mocks = vi.hoisted(() => ({
  onboardingRapido: vi.fn(),
  marcarPasoRapido: vi.fn(),
}))

vi.mock('@/pages/plataforma/consola', () => ({
  consolaService: { onboardingRapido: mocks.onboardingRapido, marcarPasoRapido: mocks.marcarPasoRapido },
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

import NegocioRapidoOnboardingPage from './NegocioRapidoOnboardingPage'
import { avanceDe, guiaCompleta } from './negocioRapidoAvance'
import type { PasoOnboarding } from '@/pages/plataforma/tiendaRapida'

const paso = (paso: string, estado: string, omitible = false): PasoOnboarding => ({ paso, estado, omitible })
const respuesta = { pasos: [paso('BODEGA', 'PENDIENTE', true)], siguiente: 'BODEGA' }

/** Promise manual: permite resolver después del desmontaje o del segundo toque. */
const esperando = () => {
  let soltar: (valor?: unknown) => void = () => {}
  const promesa = new Promise((res) => { soltar = res })
  return { promesa, soltar: (valor?: unknown) => act(async () => { soltar(valor); await promesa }) }
}

const montar = (estricto = false) => {
  const pagina = createElement(MemoryRouter, null, createElement(NegocioRapidoOnboardingPage))
  return render(createElement(estricto ? StrictMode : Fragment, null, pagina))
}

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('avanceDe y guiaCompleta', () => {
  it('avance: lista vacía 0, mitad 50 y todo terminado 100', () => {
    expect(avanceDe([])).toBe(0)
    expect(avanceDe([paso('BODEGA', 'HECHO'), paso('BODEGA', 'PENDIENTE')])).toBe(50)
    expect(avanceDe([paso('BODEGA', 'HECHO'), paso('BODEGA', 'OMITIDO')])).toBe(100)
  })
  it('guía completa exige pasos cargados y todos HECHO u OMITIDO; lista vacía cuenta como fallo de carga', () => {
    expect(guiaCompleta([])).toBe(false)
    expect(guiaCompleta([paso('BODEGA', 'HECHO'), paso('BODEGA', 'PENDIENTE')])).toBe(false)
    expect(guiaCompleta([paso('BODEGA', 'HECHO'), paso('BODEGA', 'OMITIDO')])).toBe(true)
  })
})

describe('NegocioRapidoOnboardingPage al fallar', () => {
  it('la carga se anuncia con role="status" y aria-busy, sin CTA todavía', () => {
    mocks.onboardingRapido.mockReturnValue(new Promise(() => {}))
    montar()
    expect(screen.getByRole('status').getAttribute('aria-busy')).toBe('true')
    expect(screen.queryByText('negocioRapido.onboarding.seguir')).toBeNull()
  })

  it('el fallo de carga muestra role="alert" con reintentar, y el reintento recupera la guía', async () => {
    mocks.onboardingRapido.mockRejectedValueOnce(new Error('500')).mockResolvedValueOnce({ data: respuesta })
    montar()
    expect((await screen.findByRole('alert')).textContent).toContain('negocioRapido.onboarding.error')
    expect(mocks.onboardingRapido).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: 'comprador.seguimiento.reintentar' }))
    expect((await screen.findByRole('progressbar')).getAttribute('aria-valuenow')).toBe('0')
    expect(mocks.onboardingRapido).toHaveBeenCalledTimes(2)
  })

  it('el fallo de un paso conserva la lista: avisa junto al paso con role="alert" y no apaga toda la pantalla', async () => {
    mocks.onboardingRapido.mockResolvedValue({ data: respuesta })
    mocks.marcarPasoRapido.mockRejectedValueOnce(new Error('500'))
    montar()
    await screen.findByRole('progressbar')
    fireEvent.click(screen.getByRole('button', { name: 'negocioRapido.onboarding.hecho' }))
    const alertas = await screen.findAllByRole('alert')
    expect(alertas.some((a) => a.textContent?.includes('negocioRapido.onboarding.error'))).toBe(true)
    expect(screen.getByRole('progressbar')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'negocioRapido.onboarding.omitir' })).toBeTruthy()
  })

  it('dos toques rápidos no marcan dos veces: el segundo llega con el paso ocupado', async () => {
    mocks.onboardingRapido.mockResolvedValue({ data: respuesta })
    const { promesa, soltar } = esperando()
    mocks.marcarPasoRapido.mockReturnValue(promesa)
    montar()
    await screen.findByRole('progressbar')
    const boton = screen.getByRole('button', { name: 'negocioRapido.onboarding.hecho' })
    fireEvent.click(boton)
    fireEvent.click(boton)
    await soltar({ data: respuesta })
    expect(mocks.marcarPasoRapido).toHaveBeenCalledTimes(1)
  })

  it('en StrictMode (doble montaje) la carga revive y llega a mostrar la guía', async () => {
    mocks.onboardingRapido.mockResolvedValue({ data: respuesta })
    montar(true)
    expect((await screen.findByRole('progressbar')).getAttribute('aria-valuenow')).toBe('0')
  })

  it('si la página se cierra antes de la respuesta, resolverla después no rompe ni deja rastro', async () => {
    const { promesa, soltar } = esperando()
    mocks.onboardingRapido.mockReturnValue(promesa)
    const { unmount } = montar()
    unmount()
    await soltar({ data: respuesta })
    expect(document.body.querySelector('[role="progressbar"]')).toBeNull()
    expect(document.body.querySelector('[role="status"]')).toBeNull()
  })

  it('la barra de avance es progressbar con valor, mínimo, máximo y el título como nombre; el paso actual lleva aria-current', async () => {
    mocks.onboardingRapido.mockResolvedValue({ data: respuesta })
    montar()
    const barra = await screen.findByRole('progressbar')
    expect(barra.getAttribute('aria-label')).toBe('negocioRapido.onboarding.titulo')
    expect(barra.getAttribute('aria-valuenow')).toBe('0')
    expect(barra.getAttribute('aria-valuemin')).toBe('0')
    expect(barra.getAttribute('aria-valuemax')).toBe('100')
    expect(document.querySelector('[data-paso="BODEGA"]')?.getAttribute('aria-current')).toBe('step')
  })

  it('la guía completa solo se muestra con pasos y todos HECHO u OMITIDO', async () => {
    mocks.onboardingRapido.mockResolvedValue({ data: respuesta })
    const { unmount } = montar()
    await screen.findByRole('progressbar')
    expect(screen.queryByText('negocioRapido.onboarding.completo')).toBeNull()
    unmount()
    mocks.onboardingRapido.mockResolvedValue({
      data: { pasos: [paso('BODEGA', 'HECHO'), paso('PRODUCTO', 'OMITIDO')], siguiente: null },
    })
    montar()
    expect(await screen.findByText('negocioRapido.onboarding.completo')).toBeTruthy()
  })
})
