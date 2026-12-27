import { describe, expect, it } from 'vitest'
import { ZONA_GAM } from './zonaLogistica'
import { PASOS_RECOLECCION, validarPasoRecoleccion } from './recoleccionPasos'
import type { RecoleccionCreatePayload } from './recoleccionTipos'

const form: RecoleccionCreatePayload = {
  zona: ZONA_GAM,
  direccionRecoleccion: '',
  contactoRecoleccion: '',
  telefonoRecoleccion: '',
  direccionEntrega: '',
  contactoEntrega: '',
  telefonoEntrega: '',
  notas: '',
}

describe('validarPasoRecoleccion', () => {
  it('son tres pasos: sin «Zona» (solo hay GAM, se avisa en el paso de entrega)', () => {
    expect(PASOS_RECOLECCION.map((p) => p.id)).toEqual(['pickup', 'entrega', 'notas'])
  })

  it('exige datos de pickup y entrega', () => {
    expect(validarPasoRecoleccion(0, form)).toMatch(/recolección/)
    expect(
      validarPasoRecoleccion(0, {
        ...form,
        direccionRecoleccion: 'A',
        contactoRecoleccion: 'B',
        telefonoRecoleccion: '8',
      }),
    ).toBeNull()
    expect(validarPasoRecoleccion(1, form)).toMatch(/cliente/)
  })

  it('las notas son opcionales', () => {
    expect(validarPasoRecoleccion(2, form)).toBeNull()
  })
})
