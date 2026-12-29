import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import EnvioPropioBodegaLista, {
  formEnvioPropioDesdeProps,
  hayCambioEnvioPropio,
  mensajeErrorGuardarEnvioPropio,
} from './EnvioPropioBodegaLista'
import EnvioPropioCampos from './EnvioPropioCampos'

describe('EnvioPropioBodegaLista', () => {
  it('oculta «Guardar envío propio» cuando el estado confirmado ya coincide con lo guardado', () => {
    const guardado = formEnvioPropioDesdeProps(true, 3500)
    const editado = { ...guardado, tarifa: '4000' }
    expect(hayCambioEnvioPropio(guardado, editado)).toBe(true)
    expect(hayCambioEnvioPropio(editado, editado)).toBe(false)

    const html = renderToStaticMarkup(createElement(EnvioPropioBodegaLista, {
      bodegaId: 'bodega-1',
      envioPropio: true,
      tarifa: 3500,
    }))
    expect(html).not.toContain('Guardar envío propio')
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
})
