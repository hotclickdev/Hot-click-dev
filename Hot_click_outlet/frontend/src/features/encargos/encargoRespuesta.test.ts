import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import {
  MENSAJE_MOTIVO_REQUERIDO,
  MENSAJE_PRECIO_INVALIDO,
  validarMotivoRechazo,
  validarPrecioEncargo,
} from './encargoRespuesta'

describe('validarPrecioEncargo', () => {
  it('rechaza vacío, 0, negativo, decimal y texto', () => {
    expect(validarPrecioEncargo('')).toBe(MENSAJE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('   ')).toBe(MENSAJE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('0')).toBe(MENSAJE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('-1500')).toBe(MENSAJE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('1500.5')).toBe(MENSAJE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('abc')).toBe(MENSAJE_PRECIO_INVALIDO)
  })

  it('acepta un entero de 1 en adelante', () => {
    expect(validarPrecioEncargo('1')).toBeNull()
    expect(validarPrecioEncargo('1500')).toBeNull()
  })
})

describe('validarMotivoRechazo', () => {
  it('pide el motivo cuando está vacío', () => {
    expect(validarMotivoRechazo('')).toBe(MENSAJE_MOTIVO_REQUERIDO)
    expect(validarMotivoRechazo('   ')).toBe(MENSAJE_MOTIVO_REQUERIDO)
  })

  it('acepta un motivo escrito', () => {
    expect(validarMotivoRechazo('No hay stock por ahora.')).toBeNull()
  })
})

describe('EncargoRespuestaPasos', () => {
  const codigo = readFileSync(resolve(__dirname, 'EncargoRespuestaPasos.tsx'), 'utf8')

  it('no abre WhatsApp con la cotización mientras el encargo está pendiente', () => {
    expect(codigo).not.toContain('linkWhatsAppCotizacion')
    expect(codigo).not.toContain('wa.me')
    expect(codigo).not.toContain('WhatsApp')
  })

  it('avisa que el link de pago llega por correo al aprobar', () => {
    expect(codigo).toContain('Al aprobar, el cliente recibe el link de pago por correo.')
  })
})
