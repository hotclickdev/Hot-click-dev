import type { SeguimientoPedido } from '@/services/seguimientoPedidoService'

/** Estado de la pantalla de seguimiento; `actualizacion` solo aplica en `listo`. */
export type Carga =
  | { tipo: 'cargando' }
  | { tipo: 'listo'; pedido: SeguimientoPedido; actualizacion: EstadoActualizacion }
  | { tipo: 'noEncontrado' }
  | { tipo: 'error' }

/**
 * Refresco silencioso tras confirmar recibido (o desde «Reintentar»): el pedido se queda en
 * pantalla, sin indicador de carga y sin volver a ofrecer la confirmación.
 */
export type EstadoActualizacion = 'ninguna' | 'enVuelo' | 'fallo'

export type EventoCarga =
  | { tipo: 'consultaOk'; pedido: SeguimientoPedido }
  | { tipo: 'consulta404' }
  | { tipo: 'consultaError' }
  | { tipo: 'confirmacionOk' }
  | { tipo: 'enlaceNuevo' }
  | { tipo: 'reintento' }
  | { tipo: 'reconsulta' }

export const CARGA_INICIAL: Carga = { tipo: 'cargando' }

export function reducirCarga(estado: Carga, evento: EventoCarga): Carga {
  switch (evento.tipo) {
    case 'enlaceNuevo':
    case 'reintento':
      return { tipo: 'cargando' }
    case 'reconsulta':
      return estado.tipo === 'listo' ? { ...estado, actualizacion: 'enVuelo' } : estado
    case 'consultaOk':
      if (estado.tipo === 'cargando' || estado.tipo === 'listo') {
        return { tipo: 'listo', pedido: evento.pedido, actualizacion: 'ninguna' }
      }
      return estado
    case 'consulta404':
      // En primera carga es «no encontrado»; si ya se confirmó, la confirmación quedó guardada
      // y el pedido se conserva (pasa a «Reintentar», que solo vuelve a consultar).
      return estado.tipo === 'cargando' ? { tipo: 'noEncontrado' } : conFallo(estado)
    case 'consultaError':
      return estado.tipo === 'cargando' ? { tipo: 'error' } : conFallo(estado)
    case 'confirmacionOk':
      // Solo si el pedido está a la vista: la confirmación no resucita pantallas de error.
      if (estado.tipo !== 'listo') return estado
      return { tipo: 'listo', pedido: sinPendientesDeConfirmar(estado.pedido), actualizacion: 'enVuelo' }
  }
}

function conFallo(estado: Carga): Carga {
  return estado.tipo === 'listo' ? { ...estado, actualizacion: 'fallo' } : estado
}

/** La confirmación ya se guardó en el servidor: nada vuelve a ofrecerse para confirmar. */
function sinPendientesDeConfirmar(pedido: SeguimientoPedido): SeguimientoPedido {
  return {
    ...pedido,
    paquetes: pedido.paquetes.map((p) => (p.puedeConfirmarRecibido ? { ...p, puedeConfirmarRecibido: false } : p)),
  }
}
