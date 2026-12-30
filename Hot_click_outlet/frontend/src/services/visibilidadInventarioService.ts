import api from './api'

export type DatosVisibles = { bodega: boolean; existencias: boolean; costos: boolean }

export type VisibilidadInventario = {
  disponible: boolean
  puedeConfigurar: boolean
  /** Solo llega a quien ve los datos del dueño. */
  empleado?: DatosVisibles
}

const RUTA = '/empresa/inventario-visibilidad'

export const visibilidadInventarioService = {
  // El interceptor de api ya desenvuelve `data` de la respuesta.
  ver: async () => (await api.get(RUTA)).data as VisibilidadInventario | undefined,
  guardar: (datos: DatosVisibles) => api.put(RUTA, datos),
}
