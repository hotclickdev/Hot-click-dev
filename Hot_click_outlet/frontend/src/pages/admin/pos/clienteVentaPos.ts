import type { Id } from '@/types/api'

/** Roles que el backend deja crear clientes en el CRM (POST /api/crm/clientes). */
export function puedeCrearClienteCrmPos(userRole: string | null | undefined): boolean {
  return userRole === 'ADMIN' || userRole === 'EMPRENDEDOR'
}

type NuevoCliente = { nombre: string; telefono?: string; correo?: string }
type ClienteCreado = { id?: Id; nombre?: string } | null

export type ResultadoClienteVentaPos = {
  clienteId: Id | null
  /** Cliente recién creado (para mostrarlo en la caja); null si no se creó. */
  creado: { id: Id; nombre: string } | null
  /** La creación falló y se siguió sin cliente (sin datos personales). */
  fallo: boolean
}

/**
 * Cliente de la venta. Crear el cliente en el CRM es de mejor esfuerzo: solo lo intenta quien tiene rol de dueño y,
 * si falla (403 u otro error), la venta sigue sin clienteId. Nunca bloquea el cobro.
 */
export async function resolverClienteVentaPos(args: {
  clienteElegidoId: Id | null | undefined
  nuevo: NuevoCliente | null
  puedeCrear: boolean
  crear: (c: NuevoCliente) => Promise<ClienteCreado>
}): Promise<ResultadoClienteVentaPos> {
  if (args.clienteElegidoId) return { clienteId: args.clienteElegidoId, creado: null, fallo: false }
  if (!args.nuevo || !args.puedeCrear) return { clienteId: null, creado: null, fallo: false }
  try {
    const c = await args.crear(args.nuevo)
    if (!c?.id) return { clienteId: null, creado: null, fallo: false }
    return { clienteId: c.id, creado: { id: c.id, nombre: c.nombre ?? args.nuevo.nombre }, fallo: false }
  } catch {
    return { clienteId: null, creado: null, fallo: true }
  }
}
