import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const leer = (ruta: string) => readFileSync(resolve(__dirname, ruta), 'utf8')

/**
 * «Reenviar» al crear cuenta: cada envío pide un comprobante (Turnstile) nuevo y manda
 * los mismos datos limpios del primer envío, con espera entre reenvíos (QA4-004).
 */
describe('Registro: reenvío del código con comprobación nueva', () => {
  const flujo = leer('./useRegisterFlow.ts')
  const verify = leer('./RegisterVerifyStep.tsx')
  const submit = flujo.slice(flujo.indexOf('const handleSubmit'), flujo.indexOf('const handleVerify'))
  const reenvio = flujo.slice(flujo.indexOf('const handleReenviar'))

  it('el reenvío usa una sola función de datos limpios, la misma del primer envío', () => {
    expect(flujo).toContain('const datosLimpios')
    expect(submit).toContain('datosLimpios()')
    expect(reenvio).toContain('datosLimpios()')
    expect(reenvio).not.toMatch(/\.\.\.form\b/)
  })

  it('correoRegistro guarda el correo ya limpio que se envió (con ese se verifica)', () => {
    expect(flujo).toMatch(/setCorreoRegistro\(datos\.correo\)/)
  })

  it('cada envío borra el comprobante usado y pide uno nuevo', () => {
    expect(submit).toContain("setTurnstileToken('')")
    expect(reenvio).toContain('turnstileRef.current?.reset()')
    expect(reenvio).toContain("setTurnstileToken('')")
  })

  it('la pantalla del código pide su propio comprobante con TurnstileCampo', () => {
    expect(verify).toContain('TurnstileCampo')
    expect(verify).toContain('turnstileSiteKey')
  })

  it('si Turnstile está configurado y no hay comprobante, el reenvío queda apagado', () => {
    expect(reenvio).toMatch(/TURNSTILE_SITE_KEY && !turnstileToken/)
    expect(verify).toMatch(/turnstileSiteKey && !turnstileToken/)
  })

  it('hay espera entre reenvíos con COOLDOWN_REENVIO_SEG y el temporizador se limpia al desmontar', () => {
    expect(flujo).toContain("import { COOLDOWN_REENVIO_SEG } from './reenvioVerificacion'")
    expect(reenvio).toContain('setCooldownReenvio(COOLDOWN_REENVIO_SEG)')
    expect(flujo).toContain('clearInterval(id)')
    expect(verify).toContain('login.reenviarEn')
  })

  it('dos toques rápidos no mandan dos códigos', () => {
    expect(reenvio).toMatch(/if \(loading \|\| cooldownReenvio > 0\) return/)
  })

  it('el botón de reenvío mide al menos 44 px y tiene foco visible', () => {
    expect(verify).toContain('min-h-[44px]')
    expect(verify).toContain('focus-visible:outline')
  })

  it('no deja rastro del código, el correo ni el comprobante en la consola', () => {
    expect(flujo).not.toMatch(/console\./)
    expect(verify).not.toMatch(/console\./)
  })
})
