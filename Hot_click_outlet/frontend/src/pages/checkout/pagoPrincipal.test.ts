import { describe, expect, it } from 'vitest'
import {
  BACKOFF_CONFIG_PAGO_MS, PAGO_EFECTIVO, PAGO_SINPE, PAGO_TARJETA, configPermitePagar, contraEntregaDisponible, metodoProximamente, metodoSeleccionable, proveedorDe, sinpeDestinoDesdeConfig, sinpeManualDesdeConfig, tarjetaOnvoDesdeConfig,
} from './pagoPrincipal'
import { metodosDisponibles } from './metodosPago'

describe('pago solo con ONVO', () => {
  it('ningún método va a otra pasarela que no sea ONVO o SINPE manual', () => {
    for (const habilitado of [true, false]) {
      for (const onvo of [true, false]) {
        for (const m of [PAGO_SINPE, PAGO_TARJETA, PAGO_EFECTIVO]) expect([null, 'ONVO', 'SINPE']).toContain(proveedorDe(m, habilitado, onvo))
      }
    }
  })

  it('Tarjeta siempre deshabilitada («Próximamente») y sin proveedor', () => {
    expect(metodoProximamente(PAGO_TARJETA, true)).toBe(true)
    expect(metodoProximamente(PAGO_TARJETA, false)).toBe(true)
    expect(proveedorDe(PAGO_TARJETA, true)).toBeNull()
    expect(proveedorDe(PAGO_TARJETA, false)).toBeNull()
  })

  it('SINPE manual habilitado: provider SINPE', () => {
    expect(sinpeManualDesdeConfig({ sinpeManual: true, sinpeDestino: 'DESTINO_ONVO_PRUEBA' })).toBe(true)
    // Fail-closed: sin destino ONVO publicado, SINPE manual queda «Próximamente».
    expect(sinpeManualDesdeConfig({ sinpeManual: true })).toBe(false)
    expect(sinpeManualDesdeConfig({ sinpeManual: true, sinpeDestino: '  ' })).toBe(false)
    expect(sinpeDestinoDesdeConfig({ sinpeDestino: 7 })).toBe('')
    expect(metodoProximamente(PAGO_SINPE, true)).toBe(false)
    expect(proveedorDe(PAGO_SINPE, true)).toBe('SINPE')
  })

  it('SINPE manual deshabilitado: Próximamente y sin proveedor', () => {
    expect(sinpeManualDesdeConfig({ sinpeManual: false })).toBe(false)
    expect(sinpeManualDesdeConfig({ contraEntregaNormal: true })).toBe(false)
    expect(sinpeManualDesdeConfig({ sinpeManual: 'true' })).toBe(false)
    expect(metodoProximamente(PAGO_SINPE, false)).toBe(true)
    expect(proveedorDe(PAGO_SINPE, false)).toBeNull()
    expect(proveedorDe(PAGO_SINPE)).toBeNull()
  })

  it('error o config ausente: fail-closed', () => {
    expect(sinpeManualDesdeConfig(undefined)).toBe(false)
    expect(sinpeManualDesdeConfig(null)).toBe(false)
  })

  it('efectivo fuera del checkout web (solo POS)', () => {
    expect(proveedorDe(PAGO_EFECTIVO, true, true)).toBeNull()
    expect(metodoProximamente(PAGO_EFECTIVO, true, true)).toBe(true)
  })

  it('ONVO: Tarjeta y SINPE van a ONVO solo con tarjetaOnvo; fail-closed sin config', () => {
    expect(proveedorDe(PAGO_TARJETA, false, true)).toBe('ONVO')
    expect(proveedorDe(PAGO_SINPE, true, true)).toBe('ONVO')
    expect(proveedorDe(PAGO_TARJETA, false, false)).toBeNull()
    expect(metodoProximamente(PAGO_TARJETA, false, false)).toBe(true)
    expect(metodoProximamente(PAGO_TARJETA, false, true)).toBe(false)
    expect(tarjetaOnvoDesdeConfig({ tarjetaOnvo: true })).toBe(true)
    expect(tarjetaOnvoDesdeConfig({ tarjetaOnvo: 'true' })).toBe(false)
    expect(tarjetaOnvoDesdeConfig(null)).toBe(false)
  })

  it('muestra SINPE y Tarjeta por separado', () => {
    expect(metodosDisponibles(true).map((m) => m.id)).toEqual([PAGO_SINPE, PAGO_TARJETA])
  })

  it('contra entrega solo con Envío Normal y config activa', () => {
    expect(contraEntregaDisponible(['ENVIO_NORMAL_GAM'], true)).toBe(true)
    expect(contraEntregaDisponible(['ENVIO_NORMAL_GAM', 'ENVIO_RAPIDO'], true)).toBe(false)
    expect(contraEntregaDisponible(['ENVIO_NORMAL_GAM'], false)).toBe(false)
    expect(metodosDisponibles(true).map((m) => m.titulo)).toEqual(['pagoSinpe', 'pagoTarjeta'])
  })

  it('método deshabilitado: pasa al primero disponible', () => {
    const todos = [PAGO_SINPE, PAGO_TARJETA]
    expect(metodoSeleccionable(PAGO_TARJETA, todos, true)).toBe(PAGO_SINPE)
    expect(metodoSeleccionable(PAGO_SINPE, todos, false, true)).toBe(PAGO_SINPE)
    expect(metodoSeleccionable(PAGO_EFECTIVO, todos, false, true)).toBe(PAGO_SINPE)
  })

  it('sin ningún método disponible: se queda el actual (Pagar avisa)', () => {
    expect(metodoSeleccionable(PAGO_SINPE, [PAGO_SINPE, PAGO_TARJETA], false)).toBe(PAGO_SINPE)
  })
})

describe('F1-005: config de pago', () => {
  it('solo permite pagar con la config lista', () => {
    expect(configPermitePagar('lista')).toBe(true)
    expect(configPermitePagar('cargando')).toBe(false)
    expect(configPermitePagar('error')).toBe(false)
  })
  it('reintenta como máximo 3 veces con espera corta creciente', () => {
    expect(BACKOFF_CONFIG_PAGO_MS).toHaveLength(3)
    expect([...BACKOFF_CONFIG_PAGO_MS]).toEqual([...BACKOFF_CONFIG_PAGO_MS].sort((a, b) => a - b))
    expect(Math.max(...BACKOFF_CONFIG_PAGO_MS)).toBeLessThanOrEqual(5000)
  })
})
