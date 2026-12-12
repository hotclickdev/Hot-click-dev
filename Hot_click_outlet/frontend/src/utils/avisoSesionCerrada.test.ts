import { describe, expect, it } from 'vitest'
import {
  CLAVE_AVISO_SESION,
  CODIGO_OTRO_DISPOSITIVO,
  esCierrePorOtroDispositivo,
  guardarAvisoOtroDispositivo,
  tomarAvisoOtroDispositivo,
} from './avisoSesionCerrada'

function memoria() {
  const m = new Map<string, string>()
  return {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => { m.set(k, v) },
    removeItem: (k: string) => { m.delete(k) },
  }
}

describe('H-41: aviso «tu sesión se cerró porque entraste desde otro dispositivo»', () => {
  it('reconoce el 401 del refresh con el código del servidor', () => {
    const err = { response: { status: 401, data: { success: false, data: { codigo: CODIGO_OTRO_DISPOSITIVO } } } }
    expect(esCierrePorOtroDispositivo(err)).toBe(true)
  })

  it('otros 401 (sesión vencida, reuso) no muestran el aviso', () => {
    expect(esCierrePorOtroDispositivo({ response: { status: 401, data: { success: false, message: 'x' } } })).toBe(false)
    expect(esCierrePorOtroDispositivo(new Error('red'))).toBe(false)
    expect(esCierrePorOtroDispositivo(null)).toBe(false)
  })

  it('el aviso se muestra una sola vez', () => {
    const s = memoria()
    guardarAvisoOtroDispositivo(s)
    expect(s.getItem(CLAVE_AVISO_SESION)).toBe(CODIGO_OTRO_DISPOSITIVO)
    expect(tomarAvisoOtroDispositivo(s)).toBe(true)
    expect(tomarAvisoOtroDispositivo(s)).toBe(false)
  })
})
