import type { CtxGuiaTienda } from './guiaTiendaPasos'

/** Datos que la guía lee del servidor: cada campo llega solo si su consulta terminó bien. */
export type DatosRemotos = Pick<
  CtxGuiaTienda,
  'nombreComercial' | 'contacto' | 'categoria' | 'bodegasConDireccion' | 'metodosCobro' | 'metodoCobroEnRevision' | 'tienePedidos'
>

/** Mínimo que debe pasar desde la última carga para preguntar de nuevo al volver a la pestaña. */
export const MS_ENTRE_REFRESCOS = 30_000

/** Negocios para los que ya se sabe que tienen pedidos: no se vuelve a pedir la lista. */
export type PedidosConocidos = Record<number, true>

export function debeRefrescarAlVolver(opc: { cargaEnCurso: boolean; ultimaCarga: number | null; ahora: number }): boolean {
  if (opc.cargaEnCurso) return false
  if (opc.ultimaCarga === null) return true
  return opc.ahora - opc.ultimaCarga >= MS_ENTRE_REFRESCOS
}

export function debePedirPedidos(conocidos: PedidosConocidos, empresaId: number | null): boolean {
  return empresaId !== null && conocidos[empresaId] !== true
}

export function actualizarPedidosConocidos(
  conocidos: PedidosConocidos, empresaId: number | null, datos: DatosRemotos,
): PedidosConocidos {
  if (empresaId === null || datos.tienePedidos !== true || conocidos[empresaId]) return conocidos
  return { ...conocidos, [empresaId]: true }
}

/**
 * Mezcla del refresco: si una consulta falló, su campo no llega y se conserva lo que ya se sabía
 * de ese paso (no se desmarca). Con negocio distinto no se hereda nada (prev = null).
 */
export function mezclarRemotos(prev: DatosRemotos | null, nuevo: DatosRemotos): DatosRemotos {
  const out = { ...prev } as Record<string, unknown>
  const entradas = nuevo as Record<string, unknown>
  for (const clave of Object.keys(entradas)) {
    if (entradas[clave] !== undefined) out[clave] = entradas[clave]
  }
  return out as DatosRemotos
}

/** Datos visibles en la guía: los guardados solo si son de este negocio (nada del anterior). */
/** Referencia compartida para «sin datos»: estable entre renders para no invalidar el useMemo de la guía. */
export const SIN_REMOTOS: DatosRemotos = {}

export function remotosVisibles(
  empresaId: number | null, guardados: { empresaId: number | null; datos: DatosRemotos } | null,
): DatosRemotos {
  return guardados && guardados.empresaId !== null && guardados.empresaId === empresaId ? guardados.datos : SIN_REMOTOS
}
