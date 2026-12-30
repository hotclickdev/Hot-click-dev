import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

// El render de servidor de zustand lee el estado inicial: se simula el almacén con el estado del test.
const estado = vi.hoisted(() => ({ impersonando: false, impersonacionModo: null as string | null }))
vi.mock('@/store/authStore', () => ({
  default: (selector: (s: typeof estado) => unknown) => selector(estado),
}))

import EquipoInvitarSoporte from './EquipoInvitarSoporte'

function html(): string {
  return renderToStaticMarkup(createElement(EquipoInvitarSoporte))
}

describe('EquipoInvitarSoporte (D216)', () => {
  beforeEach(() => {
    Object.assign(estado, { impersonando: false, impersonacionModo: null })
  })

  it('no aparece fuera de la vista de soporte', () => {
    expect(html()).toBe('')
  })

  it('en modo lectura solo explica cómo habilitar la escritura, sin botón de invitar', () => {
    Object.assign(estado, { impersonando: true, impersonacionModo: 'LECTURA' })
    const out = html()
    expect(out).toContain('equipoPanel.soporteLectura')
    expect(out).not.toContain('equipoPanel.soporteInvitar')
  })

  it('en modo escritura muestra «Invitar miembro (soporte)»', () => {
    Object.assign(estado, { impersonando: true, impersonacionModo: 'ESCRITURA' })
    expect(html()).toContain('equipoPanel.soporteInvitar')
  })
})
