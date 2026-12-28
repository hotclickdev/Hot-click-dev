import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'

vi.mock('@/pages/plataforma/consola', () => ({
  consolaService: { onboardingRapido: vi.fn(() => new Promise(() => {})), marcarPasoRapido: vi.fn() },
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

import NegocioRapidoOnboardingPage from './NegocioRapidoOnboardingPage'
import { avanceDe, guiaCompleta } from './negocioRapidoAvance'
import type { PasoOnboarding } from '@/pages/plataforma/tiendaRapida'

const paso = (estado: string): PasoOnboarding => ({ paso: 'BODEGA', estado, omitible: false })
const leer = (rel: string) => readFileSync(fileURLToPath(new URL(rel, import.meta.url)), 'utf8')
const html = () => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(NegocioRapidoOnboardingPage)))

describe('avanceDe y guiaCompleta', () => {
  it('avance: lista vacía 0, mitad 50 y todo terminado 100', () => {
    expect(avanceDe([])).toBe(0)
    expect(avanceDe([paso('HECHO'), paso('PENDIENTE')])).toBe(50)
    expect(avanceDe([paso('HECHO'), paso('OMITIDO')])).toBe(100)
  })
  it('guía completa exige pasos cargados y todos HECHO u OMITIDO; lista vacía cuenta como fallo de carga', () => {
    expect(guiaCompleta([])).toBe(false)
    expect(guiaCompleta([paso('HECHO'), paso('PENDIENTE')])).toBe(false)
    expect(guiaCompleta([paso('HECHO'), paso('OMITIDO')])).toBe(true)
  })
})

describe('NegocioRapidoOnboardingPage al fallar', () => {
  it('la carga se anuncia con role="status" y aria-busy, sin CTA todavía', () => {
    const cargando = html()
    expect(cargando).toContain('role="status"')
    expect(cargando).toContain('aria-busy="true"')
    expect(cargando).not.toContain('negocioRapido.onboarding.seguir')
  })

  it('el fallo de un paso conserva la lista: avisa junto al paso con role="alert" y no apaga toda la pantalla', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain('errorPaso === p.paso')
    expect(src).toContain('setErrorPaso(paso)')
    expect(src).toContain('role="alert"')
    // setEstado('error') queda solo en la carga (aplicar sin pasos y catch de cargar), no al marcar.
    expect(src.split("setEstado('error')").length - 1).toBe(2)
  })

  it('el fallo de carga ofrece reintentar con la clave de seguimiento y un toque de al menos 44 px', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain("t('comprador.seguimiento.reintentar')")
    // El toque mínimo de 44 px lo aporta min-h-11 del botón secundario (piezas).
    expect(src.split('reintentar')[1]?.split('cargar()')[0]).toContain('BOTON_SECUNDARIO')
    expect(leer('../../../pages/plataforma/piezas.tsx')).toContain('min-h-11')
    expect(src).toContain('cargar()')
  })

  it('dos toques rápidos no marcan dos veces: la referencia bloquea el segundo', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain('if (tocando.current) return')
    expect(src).toContain('tocando.current = true')
    expect(src).toContain('tocando.current = false')
  })

  it('si la página se cierra antes de la respuesta, los cambios de estado quedan guardados por vivo.current', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain('vivo.current = false')
    expect(src).toMatch(/if \(!?vivo\.current\) return/)
    expect(src.match(/if \(vivo\.current\)/g)?.length).toBeGreaterThanOrEqual(3)
  })

  it('la barra de avance es progressbar con valor, mínimo, máximo y el título como nombre; el paso actual lleva aria-current', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain('role="progressbar"')
    expect(src).toContain('aria-valuenow={avanceDe(pasos)}')
    expect(src).toContain('aria-valuemin={0}')
    expect(src).toContain('aria-valuemax={100}')
    expect(src).toContain("aria-label={t('negocioRapido.onboarding.titulo')}")
    expect(src).toContain("aria-current={actual ? 'step' : undefined}")
    expect(src).not.toContain('aria-hidden="true"')
  })

  it('la guía completa solo se muestra con pasos y todos HECHO u OMITIDO', () => {
    const src = leer('./NegocioRapidoOnboardingPage.tsx')
    expect(src).toContain('siguiente === null && guiaCompleta(pasos)')
  })
})
