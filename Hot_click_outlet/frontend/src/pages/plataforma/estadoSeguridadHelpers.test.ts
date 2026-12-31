import { describe, expect, it } from 'vitest'
import { estadoSeguridadDe, fechaHora, vistaDependencias, vistaRespaldo } from './estadoSeguridadHelpers'

describe('estado de seguridad del panel', () => {
  it('sin dato nunca se muestra como correcto', () => {
    const vacio = estadoSeguridadDe({})
    expect(vistaRespaldo(vacio.respaldo.estado).tono).toBe('neutro')
    expect(vistaDependencias(vacio.dependencias.estado).tono).toBe('neutro')
    expect(vistaRespaldo('OTRO').etiqueta).toBe('Sin dato')
    expect(fechaHora(null)).toBe('—')
    expect(fechaHora('no es fecha')).toBe('—')
  })

  it('distingue lo que está bien de lo que hay que revisar', () => {
    expect(vistaRespaldo('AL_DIA').tono).toBe('ok')
    expect(vistaRespaldo('FALLO').tono).toBe('alerta')
    expect(vistaDependencias('REVISAR').tono).toBe('alerta')
    expect(vistaDependencias('ATRASADO').tono).toBe('aviso')
  })
})
