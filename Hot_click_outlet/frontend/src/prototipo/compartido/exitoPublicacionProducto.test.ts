import { describe, expect, it } from 'vitest'
import { resultadoPublicacion } from './catalogoVendedorApi'
import { textoExitoPublicacion } from './exitoPublicacionProducto'

describe('resultadoPublicacion', () => {
  it('lee visibleCatalogo y el mensaje de la respuesta del servidor', () => {
    const res = resultadoPublicacion({ data: { visibleCatalogo: false }, mensajeServidor: 'Producto creado' })
    expect(res).toEqual({ visible: false, mensaje: 'Producto creado' })
  })
  it('sin datos asume visible (no inventa una pausa)', () => {
    expect(resultadoPublicacion(undefined)).toEqual({ visible: true, mensaje: '' })
  })
})

describe('textoExitoPublicacion', () => {
  it('visible: dice publicado', () => {
    expect(textoExitoPublicacion({ visible: true, mensaje: 'Producto creado' }).titulo).toBe('Producto publicado')
  })
  it('pausado por negocio sin aprobar: no dice publicado y explica el motivo', () => {
    const t = textoExitoPublicacion({
      visible: false,
      mensaje: 'Producto creado — se publicará en el catálogo cuando tu negocio sea aprobado',
    })
    expect(t.titulo).toBe('Producto guardado')
    expect(t.mensaje).toBe('Quedó pausado. Se publicará en el catálogo cuando tu negocio sea aprobado.')
  })
  it('pausado sin motivo legible: texto por defecto', () => {
    expect(textoExitoPublicacion({ visible: false, mensaje: '' }).mensaje).toContain('aprobemos tu negocio')
  })
})
