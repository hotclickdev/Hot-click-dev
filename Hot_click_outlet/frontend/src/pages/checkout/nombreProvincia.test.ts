import { describe, expect, it } from 'vitest'
import { nombreProvincia } from './ubicacionesCR'
import { origenPaquete } from '@/pages/pedidos/textosPedido'

describe('nombreProvincia (QA C-010)', () => {
  it('lleva la provincia guardada en mayúsculas o sin tildes a su nombre oficial', () => {
    expect(nombreProvincia('SAN JOSE')).toBe('San José')
    expect(nombreProvincia(' limon ')).toBe('Limón')
    expect(nombreProvincia('Heredia')).toBe('Heredia')
  })

  it('lo desconocido en mayúsculas pasa a mayúscula inicial; lo demás no se toca', () => {
    expect(nombreProvincia('CIUDAD QUESADA')).toBe('Ciudad Quesada')
    expect(nombreProvincia('Bocas del Toro')).toBe('Bocas del Toro')
    expect(nombreProvincia(null)).toBe('')
  })

  it('el detalle del pedido dice "Sale de San José"', () => {
    const t = (clave: string, v?: Record<string, unknown>) => `${clave}|${String(v?.provincia)}`
    expect(origenPaquete(t, { bodega: { provincia: 'SAN JOSE' }, costoEnvio: 0 })).toBe('misPedidos.paquete.saleDe|San José')
  })
})
