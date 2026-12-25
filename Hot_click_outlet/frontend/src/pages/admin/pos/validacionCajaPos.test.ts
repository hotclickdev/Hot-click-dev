import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { CODIGOS_VALIDACION_POS, codigoValidacionPos, mensajeValidacionPos } from './posHelpers'

const errCon = (codigo: string | undefined, extra: Record<string, unknown> = {}, message = 'texto del servidor') => ({
  response: { status: 400, data: { success: false, message, data: codigo ? { codigo, ...extra } : null } },
})

/** t de prueba: devuelve la clave y los parámetros para poder verificarlos. */
const t = (clave: string, opciones?: Record<string, unknown>) => `${clave}|${JSON.stringify(opciones ?? {})}`

describe('validación de la caja (F2-03/04/05/07): mensajes del servidor', () => {
  it('reconoce cada código conocido', () => {
    for (const c of CODIGOS_VALIDACION_POS) expect(codigoValidacionPos(errCon(c))).toBe(c)
  })

  it('ignora códigos desconocidos, el turno requerido y errores sin cuerpo', () => {
    expect(codigoValidacionPos(errCon('OTRO_CODIGO'))).toBeNull()
    expect(codigoValidacionPos(errCon('POS_TURNO_REQUERIDO'))).toBeNull()
    expect(codigoValidacionPos(errCon(undefined))).toBeNull()
    expect(codigoValidacionPos(null)).toBeNull()
    expect(codigoValidacionPos('x')).toBeNull()
  })

  it('con código conocido usa la clave i18n y formatea los montos', () => {
    const msg = mensajeValidacionPos(errCon('POS_MONTO_RECIBIDO_INSUFICIENTE', { recibido: 5, total: 34900 }), t)
    expect(msg).toContain('pos.validacion.POS_MONTO_RECIBIDO_INSUFICIENTE')
    expect(msg).toContain('"recibido":"5"')
    expect(msg).toContain('"total":"34.900"')
  })

  it('sin código conocido cae al texto del servidor o al respaldo', () => {
    expect(mensajeValidacionPos(errCon(undefined), t)).toBe('texto del servidor')
    expect(mensajeValidacionPos({ response: { data: {} } }, t, 'respaldo')).toBe('respaldo')
  })

  it('todos los códigos tienen texto en es, en y pt (y el de ₡0 al cerrar)', () => {
    for (const [nombre, loc] of [['es', es], ['en', en], ['pt', pt]] as const) {
      const pos = (loc as unknown as { pos: { validacion: Record<string, string>; caja: Record<string, string> } }).pos
      for (const c of CODIGOS_VALIDACION_POS) {
        expect(pos.validacion[c], `${nombre}:${c}`).toBeTruthy()
      }
      expect(pos.caja.sinEfectivo, `${nombre}:sinEfectivo`).toBeTruthy()
    }
  })
})
