import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import {
  CLAVE_MOTIVO_REQUERIDO,
  CLAVE_PRECIO_INVALIDO,
  validarMotivoRechazo,
  validarPrecioEncargo,
} from './encargoRespuesta'

describe('validarPrecioEncargo', () => {
  it('rechaza vacío, 0, negativo, decimal, texto y enteros fuera de rango seguro', () => {
    expect(validarPrecioEncargo('')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('   ')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('0')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('-1500')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('1500.5')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('abc')).toBe(CLAVE_PRECIO_INVALIDO)
    expect(validarPrecioEncargo('99999999999999999999')).toBe(CLAVE_PRECIO_INVALIDO)
  })

  it('acepta un entero de 1 en adelante', () => {
    expect(validarPrecioEncargo('1')).toBeNull()
    expect(validarPrecioEncargo('1500')).toBeNull()
    expect(validarPrecioEncargo('9007199254740991')).toBeNull()
  })
})

describe('validarMotivoRechazo', () => {
  it('pide el motivo cuando está vacío', () => {
    expect(validarMotivoRechazo('')).toBe(CLAVE_MOTIVO_REQUERIDO)
    expect(validarMotivoRechazo('   ')).toBe(CLAVE_MOTIVO_REQUERIDO)
  })

  it('acepta un motivo escrito', () => {
    expect(validarMotivoRechazo('No hay stock por ahora.')).toBeNull()
  })
})

describe('mensajes de validación en en/pt', () => {
  it('las claves de encargos existen y no devuelven la clave cruda', () => {
    for (const lng of ['en', 'pt'] as const) {
      expect(i18n.t(CLAVE_PRECIO_INVALIDO, { lng })).not.toBe(CLAVE_PRECIO_INVALIDO)
      expect(i18n.t(CLAVE_MOTIVO_REQUERIDO, { lng })).not.toBe(CLAVE_MOTIVO_REQUERIDO)
      expect(i18n.t('admin.encargos.motivoRechazoLabel', { lng })).not.toBe('motivoRechazoLabel')
      expect(i18n.t('admin.encargos.linkPagoCorreo', { lng })).not.toBe('linkPagoCorreo')
    }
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
    expect(codigo).toContain("t('admin.encargos.linkPagoCorreo')")
  })
})
