import { describe, it, expect } from 'vitest'
import { CARGA_INICIAL, reducirCarga, type Carga, type EventoCarga } from './seguimientoCarga'
import type { SeguimientoPedido } from '@/services/seguimientoPedidoService'

const PEDIDO: SeguimientoPedido = {
  numeroPedido: 'ORD-1',
  paquetes: [{ estado: 'ENVIADO', puedeConfirmarRecibido: true, recibidoConfirmado: false }],
}

const PEDIDO_ACTUALIZADO: SeguimientoPedido = {
  numeroPedido: 'ORD-1',
  paquetes: [{ estado: 'ENTREGADO', recibidoConfirmado: true }],
}

const LISTO: Carga = { tipo: 'listo', pedido: PEDIDO, actualizacion: 'ninguna', token: 'tok-1' }
const EN_VUELO: Carga = { tipo: 'listo', pedido: PEDIDO, actualizacion: 'enVuelo', token: 'tok-1' }

const reducir = (estado: Carga, ...eventos: EventoCarga[]): Carga =>
  eventos.reduce(reducirCarga, estado)

const pedidoDe = (estado: Carga): SeguimientoPedido | null => (estado.tipo === 'listo' ? estado.pedido : null)

describe('carga del seguimiento — función pura de estado', () => {
  it('primera carga: pedido a la vista, 404 a «no encontrado» y fallo a la pantalla de error', () => {
    expect(reducir(CARGA_INICIAL, { tipo: 'consultaOk', pedido: PEDIDO, token: 'tok-1' }))
      .toEqual({ tipo: 'listo', pedido: PEDIDO, actualizacion: 'ninguna', token: 'tok-1' })
    expect(reducir(CARGA_INICIAL, { tipo: 'consulta404' })).toEqual({ tipo: 'noEncontrado' })
    expect(reducir(CARGA_INICIAL, { tipo: 'consultaError' })).toEqual({ tipo: 'error' })
  })

  it('enlace nuevo vuelve a cargar: el pedido anterior no se muestra mientras llega el otro', () => {
    expect(reducir(LISTO, { tipo: 'enlaceNuevo' })).toEqual({ tipo: 'cargando' })
    expect(reducir({ tipo: 'error' }, { tipo: 'enlaceNuevo' })).toEqual({ tipo: 'cargando' })
    expect(reducir({ tipo: 'noEncontrado' }, { tipo: 'enlaceNuevo' })).toEqual({ tipo: 'cargando' })
  })

  it('una respuesta que llega tarde no resucita «no encontrado» ni la pantalla de error', () => {
    expect(reducir({ tipo: 'noEncontrado' }, { tipo: 'consultaOk', pedido: PEDIDO, token: 'tok-1' })).toEqual({ tipo: 'noEncontrado' })
    expect(reducir({ tipo: 'error' }, { tipo: 'consultaOk', pedido: PEDIDO, token: 'tok-1' })).toEqual({ tipo: 'error' })
    expect(reducir({ tipo: 'error' }, { tipo: 'consulta404' })).toEqual({ tipo: 'error' })
  })

  it('la confirmación de un enlace anterior no toca el pedido del enlace nuevo', () => {
    const nuevo = reducir(CARGA_INICIAL, { tipo: 'consultaOk', pedido: PEDIDO_ACTUALIZADO, token: 'tok-2' })
    expect(reducir(nuevo, { tipo: 'confirmacionOk', token: 'tok-1' })).toEqual(nuevo)
  })

  it('confirmación aceptada: el pedido se queda, pasa a refrescar y ya nada se ofrece para confirmar', () => {
    const siguiente = reducir(LISTO, { tipo: 'confirmacionOk', token: 'tok-1' })
    expect(siguiente).toMatchObject({ tipo: 'listo', actualizacion: 'enVuelo', token: 'tok-1' })
    expect(siguiente.tipo === 'listo' && siguiente.pedido.paquetes.every((p) => !p.puedeConfirmarRecibido)).toBe(true)
    expect(reducir(CARGA_INICIAL, { tipo: 'confirmacionOk', token: 'tok-1' })).toEqual({ tipo: 'cargando' })
  })

  it('actualización correcta: reemplaza el pedido y vuelve al estado en calma', () => {
    expect(reducir(EN_VUELO, { tipo: 'consultaOk', pedido: PEDIDO_ACTUALIZADO, token: 'tok-1' }))
      .toEqual({ tipo: 'listo', pedido: PEDIDO_ACTUALIZADO, actualizacion: 'ninguna', token: 'tok-1' })
  })

  it('actualización fallida (error o 404): conserva el pedido y muestra «Reintentar»', () => {
    expect(reducir(EN_VUELO, { tipo: 'consultaError' })).toEqual({ tipo: 'listo', pedido: PEDIDO, actualizacion: 'fallo', token: 'tok-1' })
    expect(reducir(EN_VUELO, { tipo: 'consulta404' })).toEqual({ tipo: 'listo', pedido: PEDIDO, actualizacion: 'fallo', token: 'tok-1' })
    expect(reducir(LISTO, { tipo: 'consultaError' })).toEqual({ tipo: 'listo', pedido: PEDIDO, actualizacion: 'fallo', token: 'tok-1' })
  })

  it('«Reintentar» tras el fallo solo vuelve a consultar: conserva el pedido y sin pendientes de confirmar', () => {
    const trasConfirmar = reducir(LISTO, { tipo: 'confirmacionOk', token: 'tok-1' })
    const fallo = reducir(trasConfirmar, { tipo: 'consultaError' })
    expect(fallo).toMatchObject({ tipo: 'listo', actualizacion: 'fallo' })
    expect(pedidoDe(fallo)).toEqual(pedidoDe(trasConfirmar))
    expect(pedidoDe(fallo)?.paquetes.some((p) => p.puedeConfirmarRecibido)).toBe(false)
    const enVuelo = reducir(fallo, { tipo: 'reconsulta' })
    expect(enVuelo).toMatchObject({ tipo: 'listo', actualizacion: 'enVuelo' })
    expect(pedidoDe(enVuelo)).toEqual(pedidoDe(fallo))
    expect(reducir({ tipo: 'error' }, { tipo: 'reconsulta' })).toEqual({ tipo: 'error' })
    expect(reducir(CARGA_INICIAL, { tipo: 'reconsulta' })).toEqual({ tipo: 'cargando' })
  })

  it('reintento desde la pantalla de error vuelve a mostrar el indicador de carga', () => {
    expect(reducir({ tipo: 'error' }, { tipo: 'reintento' })).toEqual({ tipo: 'cargando' })
    expect(reducir({ tipo: 'noEncontrado' }, { tipo: 'reintento' })).toEqual({ tipo: 'cargando' })
  })
})
