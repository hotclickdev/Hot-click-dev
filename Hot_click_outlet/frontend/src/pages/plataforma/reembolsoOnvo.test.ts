import { describe, expect, it, vi } from 'vitest'

vi.mock('@/services/api', () => ({ default: { post: vi.fn(() => Promise.resolve({ data: { message: 'ok' } })) } }))

import api from '@/services/api'
import i18n from '@/i18n'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { CODIGO_SINPE_MANUAL, mensajeReembolso, puedeReembolsarOnvo, REEMBOLSO_CONFIRMACION, REEMBOLSO_ERROR, reembolsoOnvoService } from './reembolsoOnvo'

describe('Reembolso por ONVO', () => {
  it('solo ADMIN ve el botón', () => {
    expect(puedeReembolsarOnvo('ADMIN')).toBe(true)
    expect(puedeReembolsarOnvo('EMPRESA')).toBe(false)
    expect(puedeReembolsarOnvo(null)).toBe(false)
  })

  it('pega al endpoint del pedido', async () => {
    await reembolsoOnvoService.reembolsar('7')
    expect(api.post).toHaveBeenCalledWith('/admin/pedidos/7/reembolso-onvo')
  })

  it('usa el mensaje del servidor o uno genérico', () => {
    expect(mensajeReembolso({ data: { message: 'Reembolso confirmado' } })).toBe('Reembolso confirmado')
    expect(mensajeReembolso({ response: { data: { message: 'ONVO rechazó' } } })).toBe('ONVO rechazó')
    expect(mensajeReembolso(new Error('x'))).toBe(REEMBOLSO_ERROR)
  })

  it('pago SINPE por ONVO: aviso traducido con la instrucción de escribir a ONVO, no el error técnico', async () => {
    const err = { response: { data: { message: 'texto del servidor', data: { codigo: CODIGO_SINPE_MANUAL } } } }
    const es = mensajeReembolso(err)
    expect(es).toBe(i18n.getFixedT('es')('reembolsoAdmin.sinpeManual'))
    expect(es).toContain('correo')
    expect(es).toContain('total')
    expect(es).not.toBe('texto del servidor')
    const anterior = i18n.language
    await i18n.changeLanguage('en')
    expect(mensajeReembolso(err)).toBe(en.reembolsoAdmin.sinpeManual)
    await i18n.changeLanguage('pt')
    expect(mensajeReembolso(err)).toBe(pt.reembolsoAdmin.sinpeManual)
    await i18n.changeLanguage(anterior)
  })

  it('la confirmación avisa que se devuelve el total', () => {
    expect(REEMBOLSO_CONFIRMACION.texto).toContain('el total')
  })

  it('la confirmación usa voseo', () => {
    expect(REEMBOLSO_CONFIRMACION.titulo).toContain('Devolvés')
    expect(REEMBOLSO_ERROR).toContain('Revisá en ONVO antes de reintentar')
  })
})
