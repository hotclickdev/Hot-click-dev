import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, vi } from 'vitest'

vi.mock('@/services/api', () => ({ default: { post: vi.fn(() => Promise.resolve({ data: { message: 'ok' } })) } }))

import api from '@/services/api'
import i18n from '@/i18n'
import en from '@/i18n/locales/en.json'
import es from '@/i18n/locales/es.json'
import pt from '@/i18n/locales/pt.json'
import {
  CODIGO_SINPE_MANUAL, confirmacionReembolso, confirmacionResolucion, esReembolsoPendiente, errorReembolso, esSinpeManual, fechaPedido, mensajeReembolso,
  plantillaSinpeManual, puedeReembolsarOnvo, reembolsoOnvoService,
} from './reembolsoOnvo'

const errSinpe = { response: { status: 409, data: { message: 'texto del servidor', data: { codigo: CODIGO_SINPE_MANUAL } } } }

async function enIdioma<T>(idioma: string, fn: () => T): Promise<T> {
  const anterior = i18n.language
  await i18n.changeLanguage(idioma)
  try {
    return fn()
  } finally {
    await i18n.changeLanguage(anterior)
  }
}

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
    expect(mensajeReembolso(new Error('x'))).toBe(errorReembolso())
  })

  it('pago SINPE por ONVO: aviso traducido con la instrucción de escribir a ONVO, no el error técnico', async () => {
    const textoEs = await enIdioma('es', () => mensajeReembolso(errSinpe))
    expect(textoEs).toBe(es.reembolsoAdmin.sinpeManual)
    expect(textoEs).toContain('correo')
    expect(textoEs).not.toBe('texto del servidor')
    expect(await enIdioma('en', () => mensajeReembolso(errSinpe))).toBe(en.reembolsoAdmin.sinpeManual)
    expect(await enIdioma('pt', () => mensajeReembolso(errSinpe))).toBe(pt.reembolsoAdmin.sinpeManual)
  })

  it('detecta el código SINPE manual solo cuando viene', () => {
    expect(esSinpeManual(errSinpe)).toBe(true)
    expect(esSinpeManual({ response: { data: { message: 'otro' } } })).toBe(false)
    expect(esSinpeManual(null)).toBe(false)
  })
})

describe('S-049: hoja de confirmación traducida', () => {
  it('en español avisa el total y usa voseo', async () => {
    const hoja = await enIdioma('es', confirmacionReembolso)
    expect(hoja.texto).toContain('el total')
    expect(hoja.titulo).toContain('Devolvés')
    expect(hoja.cta).toBe('Sí, reembolsar')
    expect(await enIdioma('es', errorReembolso)).toContain('Revisá en ONVO antes de reintentar')
  })

  it('en inglés y portugués no queda nada en español', async () => {
    const hojaEn = await enIdioma('en', confirmacionReembolso)
    expect(hojaEn).toEqual(en.reembolsoAdminUi.confirmacion)
    expect(hojaEn.cta).toBe('Yes, refund')
    const hojaPt = await enIdioma('pt', confirmacionReembolso)
    expect(hojaPt).toEqual(pt.reembolsoAdminUi.confirmacion)
    expect(hojaPt.titulo).not.toBe(es.reembolsoAdminUi.confirmacion.titulo)
  })
})

describe('S-028: plantilla de correo para reembolso SINPE manual', () => {
  const datos = { numero: 'HC-1001', monto: '₡12 500', fecha: '14 de diciembre de 2026', referencia: 'ref-abc' }

  it('lleva pedido, monto, fecha y referencia en los tres idiomas', async () => {
    for (const idioma of ['es', 'en', 'pt']) {
      const { asunto, cuerpo } = await enIdioma(idioma, () => plantillaSinpeManual(datos))
      expect(asunto).toContain('HC-1001')
      for (const valor of Object.values(datos)) expect(cuerpo).toContain(valor)
      expect(cuerpo).toContain('ONVO')
    }
  })

  it('sin referencia deja un hueco visible para completarla', async () => {
    const { cuerpo } = await enIdioma('es', () => plantillaSinpeManual({ ...datos, referencia: '  ' }))
    expect(cuerpo).toContain(es.reembolsoAdminUi.plantilla.sinReferencia)
  })

  it('no lleva direcciones de correo ni envía nada: solo arma texto', () => {
    const textos = [es, en, pt].map((l) => JSON.stringify(l.reembolsoAdminUi)).join(' ')
    expect(textos).not.toMatch(/[\w.+-]+@[\w-]+\.\w+/)
    const fuente = readFileSync(resolve(__dirname, 'PlantillaSinpeManual.tsx'), 'utf8')
    expect(fuente).not.toMatch(/mailto:|api\.(post|put)|fetch\(/)
    expect(fuente).toContain('navigator.clipboard.writeText')
  })

  it('formatea la fecha del pedido en el idioma pedido y deja el valor si no se entiende', () => {
    expect(fechaPedido('2026-12-14T10:30:00', 'es')).toContain('2026')
    expect(fechaPedido('2026-12-14T10:30:00', 'en')).toMatch(/December/)
    expect(fechaPedido('ayer', 'es')).toBe('ayer')
    expect(fechaPedido('', 'es')).toBe('')
  })
})

describe('S-048: la hoja queda encima del aviso de cookies', () => {
  it('HojaConfirmacion usa una capa mayor que la del banner (z-[65])', () => {
    const hoja = readFileSync(resolve(__dirname, 'HojaConfirmacion.tsx'), 'utf8')
    const banner = readFileSync(resolve(__dirname, '../../components/ui/cookies/marcoBarraCookies.ts'), 'utf8')
    const capa = (src: string, patron: RegExp) => Number(patron.exec(src)?.[1] ?? 0)
    const zHoja = capa(hoja, /fixed inset-0 z-\[(\d+)\]/)
    const zBanner = capa(banner, /fixed inset-x-3 z-\[(\d+)\]/)
    expect(zBanner).toBe(65)
    expect(zHoja).toBeGreaterThan(zBanner)
  })
})

describe('Resolución manual del reembolso SINPE', () => {
  it('llama a /resolucion; DEVUELTO va con confirmado=true y NO_DEVUELTO sin confirmar', async () => {
    await reembolsoOnvoService.resolver('7', 'DEVUELTO')
    expect(api.post).toHaveBeenLastCalledWith('/admin/pedidos/7/reembolso-onvo/resolucion', { resultado: 'DEVUELTO', confirmado: true })
    await reembolsoOnvoService.resolver('7', 'NO_DEVUELTO')
    expect(api.post).toHaveBeenLastCalledWith('/admin/pedidos/7/reembolso-onvo/resolucion', { resultado: 'NO_DEVUELTO', confirmado: false })
  })

  it('solo un pedido REEMBOLSO_PENDIENTE ofrece los botones', () => {
    expect(esReembolsoPendiente('REEMBOLSO_PENDIENTE')).toBe(true)
    expect(esReembolsoPendiente(' reembolso_pendiente ')).toBe(true)
    expect(esReembolsoPendiente('PAGADO')).toBe(false)
    expect(esReembolsoPendiente(null)).toBe(false)
  })

  it('un 409 de doble resolución muestra el mensaje del servidor', () => {
    const err = { response: { status: 409, data: { message: 'Este pedido no tiene un reembolso por ONVO pendiente.' } } }
    expect(mensajeReembolso(err)).toBe('Este pedido no tiene un reembolso por ONVO pendiente.')
  })

  it('los textos de confirmación existen en es, en y pt (DEVUELTO explica cierre, stock y crédito)', async () => {
    for (const idioma of ['es', 'en', 'pt']) {
      for (const r of ['DEVUELTO', 'NO_DEVUELTO'] as const) {
        const c = await enIdioma(idioma, () => confirmacionResolucion(r))
        expect(c.titulo).not.toContain('reembolsoAdminUi')
        expect(c.texto).not.toContain('reembolsoAdminUi')
        expect(c.cta).not.toContain('reembolsoAdminUi')
      }
    }
    const es1 = await enIdioma('es', () => confirmacionResolucion('DEVUELTO'))
    expect(es1.texto).toMatch(/stock/)
    expect(es1.texto).toMatch(/crédito/)
  })
})
