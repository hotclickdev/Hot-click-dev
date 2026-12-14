import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import {
  desenvolver, esDespachable, esEnvioNormal, estadoRuta, leerColones, ordenarParadas, urlMapaDireccion, urlWhatsapp,
} from './rutasReparto'

describe('rutas de reparto: helpers', () => {
  it('reconoce Envío Normal igual que el backend', () => {
    expect(esEnvioNormal('ENVIO_NORMAL')).toBe(true)
    expect(esEnvioNormal('envio_normal_gam')).toBe(true)
    expect(esEnvioNormal('DOMICILIO')).toBe(true)
    expect(esEnvioNormal('RETIRO_TIENDA')).toBe(false)
    expect(esEnvioNormal(null)).toBe(false)
  })

  it('solo ofrece pedidos en estado despachable', () => {
    expect(esDespachable('PENDIENTE')).toBe(true)
    expect(esDespachable('pagado')).toBe(true)
    expect(esDespachable('ENTREGADO')).toBe(false)
    expect(esDespachable('CANCELADO')).toBe(false)
    expect(esDespachable(undefined)).toBe(false)
  })

  it('lee colones enteros y rechaza decimales o texto', () => {
    expect(leerColones('15000')).toBe(15000)
    expect(leerColones('₡15.000')).toBe(15000)
    expect(leerColones(' 0 ')).toBe(0)
    expect(leerColones('')).toBeNull()
    expect(leerColones('12a')).toBeNull()
    expect(leerColones('-5')).toBeNull()
  })

  it('arma WhatsApp con 506 cuando el número es local', () => {
    expect(urlWhatsapp('8888-0000')).toBe('https://wa.me/50688880000')
    expect(urlWhatsapp('+506 8888 0000', 'hola')).toBe('https://wa.me/50688880000?text=hola')
    expect(urlWhatsapp('123')).toBeNull()
    expect(urlWhatsapp(null)).toBeNull()
  })

  it('codifica la dirección en el enlace de mapas', () => {
    expect(urlMapaDireccion('San José, calle 1 & 2')).toBe(
      'https://www.google.com/maps/search/?api=1&query=San%20Jos%C3%A9%2C%20calle%201%20%26%202')
  })

  it('ordena paradas por orden sin mutar', () => {
    const lista = [{ orden: 2 }, { orden: 1 }]
    expect(ordenarParadas(lista).map((p) => p.orden)).toEqual([1, 2])
    expect(lista[0].orden).toBe(2)
  })

  it('estado de la ruta: usa el del backend y si no lo deduce', () => {
    expect(estadoRuta({ estado: 'REVOCADA' })).toBe('revocada')
    expect(estadoRuta({ estado: 'ACTIVA' })).toBe('activa')
    expect(estadoRuta({ revocada: true })).toBe('revocada')
    expect(estadoRuta({ expiraEn: '2026-01-01T00:00:00Z' }, Date.parse('2026-06-01'))).toBe('vencida')
    expect(estadoRuta({ expiraEn: '2026-12-31T00:00:00Z' }, Date.parse('2026-06-01'))).toBe('activa')
  })

  it('desenvuelve ResponseDTO o cuerpo directo', () => {
    expect(desenvolver<number[]>({ success: true, data: [1] })).toEqual([1])
    expect(desenvolver<number[]>([1, 2])).toEqual([1, 2])
    expect(desenvolver<{ id: number }>({ id: 3 })).toEqual({ id: 3 })
  })
})

describe('rutas de reparto: i18n', () => {
  const claves = (o: Record<string, unknown>, prefijo = ''): string[] =>
    Object.entries(o).flatMap(([k, v]) => (v && typeof v === 'object' ? claves(v as Record<string, unknown>, `${prefijo}${k}.`) : [`${prefijo}${k}`]))

  it.each(['repartidorRuta', 'rutasRepartoAdmin'] as const)('%s tiene las mismas claves en es/en/pt', (bloque) => {
    const base = claves(es[bloque]).sort()
    expect(base.length).toBeGreaterThan(10)
    expect(claves(en[bloque]).sort()).toEqual(base)
    expect(claves(pt[bloque]).sort()).toEqual(base)
  })
})
