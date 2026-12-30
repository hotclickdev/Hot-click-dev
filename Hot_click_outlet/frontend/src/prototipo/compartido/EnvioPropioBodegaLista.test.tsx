// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { act, createElement } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import EnvioPropioBodegaLista, {
  formEnvioPropioDesdeProps,
  hayCambioEnvioPropio,
  mensajeErrorGuardarEnvioPropio,
} from './EnvioPropioBodegaLista'
import EnvioPropioCampos from './EnvioPropioCampos'
import { renderToStaticMarkup } from 'react-dom/server'

vi.mock('./bodegasVendedorApi', () => ({ guardarEnvioPropioBodega: vi.fn() }))
import { guardarEnvioPropioBodega } from './bodegasVendedorApi'

const guardarEnvioPropioBodegaMock = vi.mocked(guardarEnvioPropioBodega)

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

const TEXTO_GUARDAR = 'Guardar envío propio'
const TEXTO_GUARDADO = 'Listo, guardamos el envío propio de esta bodega.'

/** El botón «Guardar envío propio» es el único <button> sin role="switch" (el interruptor usa switch). */
function botonGuardar(raiz: HTMLElement): HTMLButtonElement | null {
  return Array.from(raiz.querySelectorAll('button')).find((b) => b.getAttribute('role') !== 'switch') ?? null
}

describe('EnvioPropioBodegaLista', () => {
  let contenedor: HTMLElement
  let raiz: Root

  beforeEach(() => {
    guardarEnvioPropioBodegaMock.mockReset()
    guardarEnvioPropioBodegaMock.mockResolvedValue(undefined)
    contenedor = document.createElement('div')
    document.body.appendChild(contenedor)
    raiz = createRoot(contenedor)
  })

  function render(props: { bodegaId: string; envioPropio?: boolean; tarifa?: number }) {
    act(() => {
      raiz.render(createElement(EnvioPropioBodegaLista, props))
    })
  }

  /** Cambia la tarifa a 4000 usando los campos reales (interruptor ya activo). */
  function editarTarifa() {
    const campo = contenedor.querySelector('input[inputmode="numeric"], input[inputMode="numeric"]') as HTMLInputElement
    const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')!.set!
    setter.call(campo, '4000')
    campo.dispatchEvent(new window.Event('input', { bubbles: true }))
  }

  it('muestra el botón cuando hay cambios y lo oculta tras guardar', async () => {
    render({ bodegaId: 'bodega-1', envioPropio: true, tarifa: 3500 })
    expect(botonGuardar(contenedor)).toBeNull()

    act(() => { editarTarifa() })
    expect(botonGuardar(contenedor)).not.toBeNull()
    expect(contenedor.textContent).toContain(TEXTO_GUARDAR)

    await act(async () => { botonGuardar(contenedor)!.click() })

    expect(guardarEnvioPropioBodegaMock).toHaveBeenCalledWith('bodega-1', { activo: true, tarifa: '4000' })
    expect(botonGuardar(contenedor)).toBeNull()
    act(() => { raiz.unmount() })
  })

  it('resetea el estado al cambiar de bodega y descarta la respuesta tardía de la bodega anterior', async () => {
    let resolverTardio: (() => void) | null = null
    guardarEnvioPropioBodegaMock.mockImplementation(
      () => new Promise<void>((res) => { resolverTardio = res }),
    )

    render({ bodegaId: 'bodega-1', envioPropio: true, tarifa: 3500 })
    act(() => { editarTarifa() })
    await act(async () => { botonGuardar(contenedor)!.click() })

    act(() => {
      raiz.render(createElement(EnvioPropioBodegaLista, { bodegaId: 'bodega-2', envioPropio: true, tarifa: 3500 }))
    })
    expect(botonGuardar(contenedor)).toBeNull()

    await act(async () => { resolverTardio!() })

    expect(contenedor.textContent).not.toContain(TEXTO_GUARDADO)
    expect(botonGuardar(contenedor)).toBeNull()
    act(() => { raiz.unmount() })
  })

  it('muestra el mensaje del servidor en un 400 de validación y cae en el genérico si no viene', () => {
    const servidor = 'La tarifa debe ser un monto entero en colones'
    expect(mensajeErrorGuardarEnvioPropio(
      { response: { status: 400, data: { message: servidor } } },
      'genérico',
    )).toBe(servidor)
    expect(mensajeErrorGuardarEnvioPropio(
      { response: { status: 400, data: { message: '   ' } } },
      'genérico',
    )).toBe('genérico')
    expect(mensajeErrorGuardarEnvioPropio(
      { response: { status: 500, data: { message: servidor } } },
      'genérico',
    )).toBe('genérico')
    expect(mensajeErrorGuardarEnvioPropio(new Error('Network Error'), 'genérico')).toBe('genérico')
  })

  it('la tarifa del envío propio usa teclado numérico', () => {
    const html = renderToStaticMarkup(createElement(EnvioPropioCampos, {
      valor: { activo: true, tarifa: '' },
      onChange: () => {},
    }))
    expect(html).toContain('inputMode="numeric"')
  })

  it('helpers puros: detección de cambio y estado inicial desde props', () => {
    const guardado = formEnvioPropioDesdeProps(true, 3500)
    expect(guardado).toEqual({ activo: true, tarifa: '3500' })
    const editado = { ...guardado, tarifa: '4000' }
    expect(hayCambioEnvioPropio(guardado, editado)).toBe(true)
    expect(hayCambioEnvioPropio(editado, editado)).toBe(false)
  })
})
