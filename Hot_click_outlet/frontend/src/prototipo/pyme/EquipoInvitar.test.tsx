import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const control = vi.hoisted(() => ({
  estados: [] as unknown[],
  cursor: 0,
  finalizar: null as (() => unknown) | null,
}))

vi.mock('react', async (importOriginal) => {
  const real = await importOriginal<typeof import('react')>()
  function useState<T>(inicial: T | (() => T)) {
    const i = control.cursor++
    if (!(i in control.estados)) {
      control.estados[i] = typeof inicial === 'function' ? (inicial as () => T)() : inicial
    }
    const set = (valor: T | ((prev: T) => T)) => {
      control.estados[i] = typeof valor === 'function'
        ? (valor as (prev: T) => T)(control.estados[i] as T)
        : valor
    }
    return [control.estados[i] as T, set] as const
  }
  return { ...real, useState }
})

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (clave: string, respaldo?: unknown) => (typeof respaldo === 'string' ? respaldo : clave),
  }),
}))

vi.mock('@/components/ui/Toast', () => ({
  useToast: () => () => {},
}))

vi.mock('../compartido/FormularioPorPasos', () => ({
  default: (props: { onFinalizar: () => unknown }) => {
    control.finalizar = props.onFinalizar
    return null
  },
}))

vi.mock('../compartido/ui', () => ({
  Boton: () => null,
  Campo: () => null,
}))

vi.mock('@/services/equipoService', async (importOriginal) => {
  const real = await importOriginal<typeof import('@/services/equipoService')>()
  return { equipoService: { ...real.equipoService, invitar: vi.fn() } }
})

import EquipoInvitar from './EquipoInvitar'
import { EditorRol } from './EquipoPage'
import { equipoService } from '@/services/equipoService'

describe('EquipoInvitar', () => {
  beforeEach(() => {
    control.estados.length = 0
    control.cursor = 0
    control.finalizar = null
    vi.mocked(equipoService.invitar).mockReset()
  })

  it('muestra el error inline con role="alert" cuando falla la invitación', async () => {
    const props = { onCerrar: () => {}, onInvitado: () => {} }
    const inicial = renderToStaticMarkup(createElement(EquipoInvitar, props))
    expect(inicial).not.toContain('role="alert"')
    expect(control.finalizar).not.toBeNull()

    vi.mocked(equipoService.invitar).mockRejectedValueOnce({
      response: { data: { message: 'Correo ya invitado' } },
    })
    await control.finalizar?.()

    control.cursor = 0
    const conError = renderToStaticMarkup(createElement(EquipoInvitar, props))
    expect(conError).toContain('role="alert"')
    expect(conError).toContain('Correo ya invitado')
  })
})

describe('EditorRol', () => {
  it('muestra la descripción del rol seleccionado debajo del selector', () => {
    const html = renderToStaticMarkup(createElement(EditorRol, {
      miembro: { id: 2, nombre: 'Eva', rolEnEmpresa: 'EDITOR' },
      nombre: 'Eva',
      onCerrar: () => {},
      onRolCambiado: () => {},
    }))
    expect(html).toContain('Vende en la caja, atiende pedidos y maneja productos y stock')
  })
})
