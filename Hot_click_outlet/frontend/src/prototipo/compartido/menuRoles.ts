/**
 * Acciones del menú principal PYME / Negocio Plus, filtradas por capacidad y no por rol:
 * el servidor manda qué puede abrir cada miembro y `puedeSegmento` (vía `usePuedeSegmento`)
 * resuelve cada segmento; con `capacidades` null (dueño o datos cargando) se ve todo, como antes.
 * Antes esto decidía «MIS SUCURSALES» comparando el rol con EDITOR/LECTOR/PROPIETARIO,
 * valores que `userRole` no toma en la práctica.
 */
export type AccionMenu = {
  segmento: string
  titulo: string
  detalle: string
  conBadge?: boolean
}

const ACCION_SUCURSALES: AccionMenu = {
  segmento: 'sucursales',
  titulo: 'MIS SUCURSALES',
  detalle: 'Ventas e inventario del grupo',
}

const ACCIONES_BASE: AccionMenu[] = [
  { segmento: 'productos', titulo: 'PRODUCTOS SUBIDOS', detalle: 'Gestioná tu catálogo' },
  { segmento: 'encargos', titulo: 'ENCARGOS', detalle: 'Cotizá pedidos a medida', conBadge: true },
  { segmento: 'recoleccion', titulo: 'HOTCLICK LO LLEVA', detalle: 'HotClick pasa por tu paquete y lo entrega' },
  { segmento: 'reportes', titulo: 'VER REPORTES', detalle: 'Ventas y rendimiento' },
  { segmento: 'opciones', titulo: 'OPCIONES', detalle: 'Ajustes de tu negocio' },
]

/**
 * Acciones visibles del menú. Sucursales va solo en Plus y exige la capacidad `sucursales`
 * (mismo segmento que su ruta en NegocioPlusRoutes y que el menú lateral en sellerGrupos;
 * ojo: no es `bodegas`, que pide `stock` y sí tienen los empleados).
 */
export function accionesVisibles(esPlus: boolean, puedeSeg: (segmento: string) => boolean): AccionMenu[] {
  const acciones = esPlus
    ? [...ACCIONES_BASE.slice(0, 3), ACCION_SUCURSALES, ...ACCIONES_BASE.slice(3)]
    : [...ACCIONES_BASE]
  return acciones.filter((accion) => puedeSeg(accion.segmento))
}
