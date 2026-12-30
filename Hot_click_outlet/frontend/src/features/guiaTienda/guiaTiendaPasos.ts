/**
 * Guía «Dejá tu tienda lista»: 8 pasos obligatorios + 2 opcionales, con progreso.
 * Lógica pura (sin red ni React): el hook arma el contexto y esto decide qué está hecho,
 * qué sigue y qué está bloqueado. Ver PROPUESTA_TOUR_Y_ONBOARDING (sección B).
 */

export type PasoGuiaId =
  | 'negocio' | 'aprobacion' | 'plan' | 'datos' | 'entrega' | 'producto' | 'cobro' | 'publicar'
  | 'equipo' | 'venta'

export type EstadoPaso = 'hecho' | 'siguiente' | 'pendiente' | 'bloqueado'

/** Destino dentro del panel; el componente lo convierte en ruta según el plan (`null` = solo informativo). */
export type DestinoPaso = 'plan' | 'negocio' | 'productoNuevo' | 'bodegas' | 'cobro' | 'tienda' | 'equipo' | 'pedidos' | null

export type CtxGuiaTienda = {
  empresaId?: number | null
  estadoEmpresa?: string | null
  visibilidadPublica?: boolean | null
  /** `REQUIERE_MEMBRESIA` = plan elegido pero sin pagar. */
  estadoPlan?: string | null
  /** Plan del panel actual; la guía del Emprendedor no sugiere el paso opcional de equipo. */
  planPanel?: 'emprendedor' | 'pyme' | 'negocioPlus'
  nombreComercial?: string | null
  /** WhatsApp o teléfono de contacto. */
  contacto?: string | null
  categoria?: string | null
  totalProductos?: number | null
  maxProductos?: number | null
  /** Bodegas con dirección cargada. */
  bodegasConDireccion?: number | null
  /** Cuentas de cobro (SINPE/IBAN) registradas, sin contar si ya las verificó HotClick. */
  metodosCobro?: number | null
  /** Hay una cuenta registrada que HotClick todavía está verificando. */
  metodoCobroEnRevision?: boolean
  /** Personas del negocio contando al dueño. */
  usuarios?: number | null
  maxUsuarios?: number | null
  tienePedidos?: boolean | null
}

/** Claves de texto (i18n `admin.vendedor.guiaTienda.bloqueo.*` / `.nota.*`). */
export type ClaveBloqueo =
  | 'productoSinBodega' | 'publicarSinProducto' | 'publicarSinAprobacion' | 'membresiaSinPagar'
  | 'ventaSinPlan' | 'ventaSinProducto'
export type ClaveNota = 'pendienteAprobacion' | 'rechazado' | 'suspendido' | 'membresia' | 'cobroNoBloquea' | 'cobroEnRevision' | 'topeProductos'

export type PasoGuia = {
  id: PasoGuiaId
  estado: EstadoPaso
  opcional: boolean
  /** Paso recomendado que NO bloquea publicar ni vender (cuenta de cobro). */
  recomendado: boolean
  destino: DestinoPaso
  bloqueo?: ClaveBloqueo
  nota?: ClaveNota
  /** Uso del plan para mostrar «12 de 50» (paso de productos y equipo). */
  uso?: { actual: number; max: number }
}

export type GuiaTienda = {
  pasos: PasoGuia[]
  obligatorios: PasoGuia[]
  hechos: number
  total: number
  porcentaje: number
  completa: boolean
  /** Primer paso obligatorio que el dueño puede hacer ahora (null si no hay o está completa). */
  siguiente: PasoGuia | null
}

export const TOTAL_OBLIGATORIOS = 8

function limiteValido(max?: number | null): max is number {
  return typeof max === 'number' && max > 0
}

/**
 * Orden: negocio, aprobación, plan, datos, bodega, producto, cobro (recomendado), publicar; opcionales equipo y venta.
 * Un paso solo sale bloqueado (gris, con candado) cuando el servidor realmente lo exige:
 *  - Producto: `ProductoWriteOperations` rechaza el alta sin bodega del negocio («Creá una bodega antes de publicar»).
 *    No exige aprobación ni plan activo: con negocio sin aprobar o membresía sin pagar se puede preparar la tienda.
 *  - Publicar: el catálogo público exige producto, negocio ACTIVO y membresía confirmada.
 *  - Primera venta: `MembresiaSinPagarVentaInterceptor` responde 403 si la membresía no está confirmada.
 * Datos, bodega y cuenta de cobro no dependen de nada (el servidor no lo exige), por eso nunca salen bloqueados.
 */
export function construirGuiaTienda(ctx: CtxGuiaTienda): GuiaTienda {
  const aprobada = ctx.estadoEmpresa === 'ACTIVO'
  const planPagado = ctx.estadoPlan != null && ctx.estadoPlan !== 'REQUIERE_MEMBRESIA'
  const tieneProducto = (ctx.totalProductos ?? 0) > 0
  const publicada = aprobada && ctx.visibilidadPublica === true

  const hecho: Record<PasoGuiaId, boolean> = {
    negocio: ctx.empresaId != null,
    aprobacion: aprobada,
    plan: planPagado,
    datos: [ctx.nombreComercial, ctx.contacto, ctx.categoria].every((v) => (v ?? '').trim().length > 0),
    producto: tieneProducto,
    entrega: (ctx.bodegasConDireccion ?? 0) > 0,
    // Cuenta registrada cuenta como hecha aunque HotClick la esté verificando: ya no hay nada más que hacer.
    cobro: (ctx.metodosCobro ?? 0) > 0,
    publicar: publicada,
    equipo: (ctx.usuarios ?? 0) > 1,
    venta: ctx.tienePedidos === true,
  }

  const bloqueoPublicar: ClaveBloqueo | undefined = !tieneProducto
    ? 'publicarSinProducto'
    : !aprobada ? 'publicarSinAprobacion'
      : !planPagado ? 'membresiaSinPagar' : undefined

  const notaAprobacion: ClaveNota | undefined = aprobada ? undefined
    : ctx.estadoEmpresa === 'RECHAZADO' ? 'rechazado'
      : ctx.estadoEmpresa === 'SUSPENDIDO' || ctx.estadoEmpresa === 'INACTIVO' ? 'suspendido'
        : 'pendienteAprobacion'

  const base: Omit<PasoGuia, 'estado'>[] = [
    { id: 'negocio', opcional: false, recomendado: false, destino: null },
    { id: 'aprobacion', opcional: false, recomendado: false, destino: null, nota: notaAprobacion },
    { id: 'plan', opcional: false, recomendado: false, destino: 'plan', nota: planPagado ? undefined : 'membresia' },
    { id: 'datos', opcional: false, recomendado: false, destino: 'negocio' },
    { id: 'entrega', opcional: false, recomendado: false, destino: 'bodegas' },
    {
      id: 'producto', opcional: false, recomendado: false, destino: 'productoNuevo',
      bloqueo: tieneProducto || hecho.entrega ? undefined : 'productoSinBodega',
      uso: limiteValido(ctx.maxProductos) ? { actual: ctx.totalProductos ?? 0, max: ctx.maxProductos } : undefined,
      nota: limiteValido(ctx.maxProductos) && (ctx.totalProductos ?? 0) >= ctx.maxProductos ? 'topeProductos' : undefined,
    },
    {
      id: 'cobro', opcional: false, recomendado: true, destino: 'cobro',
      nota: hecho.cobro ? (ctx.metodoCobroEnRevision ? 'cobroEnRevision' : undefined) : 'cobroNoBloquea',
    },
    { id: 'publicar', opcional: false, recomendado: false, destino: 'tienda', bloqueo: publicada ? undefined : bloqueoPublicar },
  ]
  if (ctx.planPanel !== 'emprendedor') {
    base.push({
      id: 'equipo', opcional: true, recomendado: false, destino: 'equipo',
      uso: limiteValido(ctx.maxUsuarios) ? { actual: ctx.usuarios ?? 0, max: ctx.maxUsuarios } : undefined,
    })
  }
  base.push({
    id: 'venta', opcional: true, recomendado: false, destino: 'pedidos',
    bloqueo: hecho.venta ? undefined : !planPagado ? 'ventaSinPlan' : !tieneProducto ? 'ventaSinProducto' : undefined,
  })

  // «Siguiente» = primer obligatorio pendiente que el dueño puede accionar (aprobación es solo informativa).
  const idSiguiente = base.find((p) => !p.opcional && !hecho[p.id] && p.destino !== null && !p.bloqueo)?.id
  const pasos: PasoGuia[] = base.map((p) => ({
    ...p,
    estado: hecho[p.id] ? 'hecho' : p.bloqueo ? 'bloqueado' : p.id === idSiguiente ? 'siguiente' : 'pendiente',
  }))

  const obligatorios = pasos.filter((p) => !p.opcional)
  const hechos = obligatorios.filter((p) => p.estado === 'hecho').length
  const total = obligatorios.length
  return {
    pasos,
    obligatorios,
    hechos,
    total,
    porcentaje: Math.round((hechos / total) * 100),
    completa: hechos === total,
    siguiente: pasos.find((p) => p.id === idSiguiente) ?? null,
  }
}

// ── Persistencia local (caché inmediata; no depende del servidor) ──

export type PrefGuia = { oculta: boolean; colapsada: boolean }
export const PREF_GUIA_INICIAL: PrefGuia = { oculta: false, colapsada: false }

export function claveStorageGuia(empresaId: number | null | undefined): string {
  return `hc-guia-tienda-v1:${empresaId ?? 'sin-negocio'}`
}

export function leerPrefGuia(storage: Pick<Storage, 'getItem'> | null, empresaId: number | null | undefined): PrefGuia {
  try {
    const crudo = storage?.getItem(claveStorageGuia(empresaId))
    if (!crudo) return PREF_GUIA_INICIAL
    const p = JSON.parse(crudo) as Partial<PrefGuia>
    return { oculta: p.oculta === true, colapsada: p.colapsada === true }
  } catch {
    return PREF_GUIA_INICIAL
  }
}

export function guardarPrefGuia(storage: Pick<Storage, 'setItem'> | null, empresaId: number | null | undefined, pref: PrefGuia): void {
  try {
    storage?.setItem(claveStorageGuia(empresaId), JSON.stringify(pref))
  } catch {
    /* sin almacenamiento: la preferencia vale solo en esta sesión */
  }
}

/** Segmento relativo al panel. El Emprendedor cuelga plan, datos, bodegas y cobro de `opciones/`. */
export function segmentoDestino(destino: Exclude<DestinoPaso, null>, planPanel: CtxGuiaTienda['planPanel']): string {
  const bajoOpciones = planPanel === 'emprendedor' ? 'opciones/' : ''
  switch (destino) {
    case 'plan': return `${bajoOpciones}plan`
    case 'negocio': return `${bajoOpciones}negocio`
    case 'bodegas': return `${bajoOpciones}bodegas`
    case 'cobro': return `${bajoOpciones}cobro`
    case 'productoNuevo': return 'productos/nuevo'
    case 'tienda': return 'tienda'
    case 'equipo': return 'equipo'
    case 'pedidos': return 'pedidos'
  }
}
