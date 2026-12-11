import { PLAN_PRECIOS, diasPruebaPlan, textoComision, textoPrimerMesGratis, textoPrimerMesLuego, type ClavePlan } from '@/config/planesPrecios'
import type { CupoEmprende } from '@/services/emprendeCupoService'
import { montoPlanVisible, rotuloPrecioLista, textoPrecioCatalogo } from '@/features/billing/montoPlan'
import type { PasoFormulario } from '@/prototipo/compartido/formularioPorPasosHelpers'
import type { Id } from '@/types/api'
import type { PlanId } from './plan'

export type PlanUi = {
  id: Id
  nombreApi: string
  nombre: string
  /** Mensualidad en la moneda del backend (precioUsd + moneda = lo que cobra ONVO); sin monto, etiqueta sin cifra. */
  precio: string
  /** «Precio de lista» para Emprendedor con monto; si no, null. */
  rotuloPrecio: string | null
  /** Regla previa del paso de verificación (precioMensual legado en 0). No se muestra. */
  sinMensualidadLegado: boolean
  /** Monto a confirmar en el pago. Null si el backend no mandó cifra. */
  monto: string | null
  beneficios: readonly string[]
  /** Lo que el plan NO trae (sin IA, sin CRM, sin compras): se muestra aparte, nunca con la marca de incluido. */
  noIncluye: readonly string[]
  cta: string | null
  /** «Primer mes gratis, luego ₡12.900/mes» si el backend ofrece días gratis para este plan; si no, null. */
  pruebaGratis: string | null
}

/**
 * Beneficios sin montos ni cifras: la comisión, los productos, las bodegas, el equipo, las cajas, la IA, las compras y el CRM
 * salen del plan del API (NP-1/NP-2, P1-4). Aquí quedan solo los textos que el API no publica.
 */
export const BENEFICIOS_PLAN: Record<string, readonly string[]> = {
  EMPRENDEDOR: ['Reportes básicos'],
  PYME: ['Reportes avanzados'],
  NEGOCIO_PLUS: ['Todo lo de PYME', 'Multi-sucursal', 'Soporte prioritario'],
}

export type PlanApiTuPlan = {
  id: Id
  nombre: string
  precioMensual?: number
  precioUsd?: number | null
  /** Moneda ISO del monto (PLANES_MONEDA del backend). */
  moneda?: string | null
  comisionPorcentaje?: number | string
  comisionMinimaCrc?: number
  maxProductos?: number
  maxBodegas?: number
  /** Personas que pueden trabajar en el negocio, el dueño incluido (-1 = sin tope). */
  maxUsuarios?: number
  /** Cajas POS (-1 = sin tope). */
  maxCajas?: number
  /** Créditos de Hot IA por mes (-1 = sin tope, 0 = sin IA). */
  maxCreditosAi?: number
  tieneCrm?: boolean
  tieneCompras?: boolean
  /** Días gratis que ofrece el plan (0 o ausente = ninguno). */
  diasPrueba?: number | null
}

type Rasgo = { texto: string; incluido: boolean }

/** Equipo, cajas POS, créditos de IA, compras y CRM del plan, con lo que publica el API (P1-4 y P1-6). */
export function rasgosDelPlan(p: PlanApiTuPlan): Rasgo[] {
  const r: Rasgo[] = []
  if (p.maxUsuarios != null) {
    const n = p.maxUsuarios
    r.push({ incluido: true, texto: n < 0 ? 'Equipo sin límite de personas' : n <= 1 ? 'Solo vos (1 persona, sin equipo)' : `Equipo de hasta ${n} personas` })
  }
  if (p.maxCajas != null) {
    const n = p.maxCajas
    if (n === 0) r.push({ incluido: false, texto: 'Sin caja POS' })
    else r.push({ incluido: true, texto: n < 0 ? 'Cajas POS sin límite' : n === 1 ? '1 caja POS' : `${n} cajas POS` })
  }
  if (p.maxCreditosAi != null) {
    const n = p.maxCreditosAi
    if (n === 0) r.push({ incluido: false, texto: 'Sin Hot IA' })
    else r.push({ incluido: true, texto: n < 0 ? 'Hot IA sin límite' : `Hot IA: ${n} ${n === 1 ? 'crédito' : 'créditos'} al mes (1 crédito = 1 pregunta)` })
  }
  if (p.tieneCompras != null) {
    r.push(p.tieneCompras ? { incluido: true, texto: 'Órdenes de compra a proveedores' } : { incluido: false, texto: 'Sin órdenes de compra' })
  }
  if (p.tieneCrm != null) {
    r.push(p.tieneCrm ? { incluido: true, texto: 'CRM de clientes' } : { incluido: false, texto: 'Sin CRM' })
  }
  return r
}

function beneficiosDesdeApi(p: PlanApiTuPlan): { incluye: string[]; noIncluye: string[] } {
  const respaldo = PLAN_PRECIOS[p.nombre as ClavePlan]
  const pct = p.comisionPorcentaje != null ? Number(p.comisionPorcentaje) : respaldo?.comisionPct
  const lista: string[] = []
  if (p.maxProductos != null) lista.push(p.maxProductos < 0 ? 'Productos ilimitados' : `Hasta ${p.maxProductos} productos publicados`)
  if (pct != null && !Number.isNaN(pct)) {
    const c = textoComision(pct, 0) // V185: sin mínimo por venta
    lista.push(`Comisión ${c}`)
  }
  if (p.maxBodegas != null) lista.push(p.maxBodegas < 0 ? 'Bodegas sin límite' : p.maxBodegas === 1 ? '1 bodega' : `${p.maxBodegas} bodegas`)
  const rasgos = rasgosDelPlan(p)
  return {
    incluye: [...lista, ...rasgos.filter((x) => x.incluido).map((x) => x.texto), ...(BENEFICIOS_PLAN[p.nombre] ?? [])],
    noIncluye: rasgos.filter((x) => !x.incluido).map((x) => x.texto),
  }
}

export const CTA_PLAN: Record<string, string> = {
  EMPRENDEDOR: 'Bajar a Emprendedor',
  PYME: 'Mejorar a PYME',
  NEGOCIO_PLUS: 'Mejorar a Negocio Plus',
}

export const PASOS_CAMBIAR_PLAN: readonly PasoFormulario[] = [
  { id: 'elegir', titulo: 'Elegí tu plan' },
  { id: 'confirmar', titulo: 'Confirmá el cambio' },
]

export const TOTAL_PASOS_PLAN = 3

export function etiquetaPlan(nombre: string): string {
  if (nombre === 'NEGOCIO_PLUS') return 'Negocio Plus'
  if (nombre === 'EMPRENDEDOR') return 'Emprendedor'
  return nombre
}

export function mapSellerPlanIdToApi(id: PlanId): string {
  if (id === 'pyme') return 'PYME'
  if (id === 'negocioPlus') return 'NEGOCIO_PLUS'
  return 'EMPRENDEDOR'
}

export function mapApiPlanToUi(p: PlanApiTuPlan): PlanUi {
  const { incluye, noIncluye } = beneficiosDesdeApi(p)
  return {
    id: p.id,
    nombreApi: p.nombre,
    nombre: etiquetaPlan(p.nombre),
    precio: textoPrecioCatalogo(p),
    rotuloPrecio: rotuloPrecioLista(p),
    sinMensualidadLegado: Number(p.precioMensual ?? 0) === 0,
    monto: montoPlanVisible(p),
    beneficios: incluye,
    noIncluye,
    cta: CTA_PLAN[p.nombre] ?? `Cambiar a ${p.nombre}`,
    pruebaGratis: textoPrimerMesLuego(diasPruebaPlan(p.nombre, p.diasPrueba), Number(p.precioUsd), p.moneda),
  }
}

/** NP-3: antes de confirmar un plan de pago hay que verificar el correo (el backend devuelve 400 si no). */
export function requiereVerificarCorreo(plan: PlanUi | null, correoVerificado: boolean | null | undefined): boolean {
  return plan != null && !plan.sinMensualidadLegado && correoVerificado !== true
}

export function validarPasoElegirPlan(
  planElegido: PlanUi | null,
  planActualApi: string,
): string | null {
  if (!planElegido) return 'Elegí un plan para continuar.'
  if (planElegido.nombreApi === planActualApi) return 'Ese ya es tu plan actual.'
  return null
}

type CupoParaTexto = Pick<CupoEmprende, 'limite' | 'cuposGratisDisponibles' | 'periodoGratis' | 'diasGratisConCupo' | 'diasGratisSinCupo'>

/** «2 meses» si los días son múltiplo exacto de 30; si no, «N días». Respaldo cuando el API no manda `periodoGratis`. */
function periodoDesdeDias(dias: unknown): string | null {
  const n = Number(dias)
  if (!Number.isInteger(n) || n <= 0) return null
  if (n % 30 !== 0) return `${n} días`
  const meses = n / 30
  return meses === 1 ? '1 mes' : `${meses} meses`
}

/**
 * Trial de Emprendedor para «Tu Plan» (P1-4): «2 meses gratis para los primeros 70» mientras queden cupos; sin cupos,
 * el mes normal. Las cifras salen de `GET /public/emprende/cupos` (el servidor las calcula); sin dato no se escribe nada.
 */
export function textoTrialEmprendedor(cupo: CupoParaTexto | null | undefined): string | null {
  if (!cupo || !(cupo.limite > 0)) return null
  const periodo = (cupo.periodoGratis ?? '').trim() || periodoDesdeDias(cupo.diasGratisConCupo)
  if (cupo.cuposGratisDisponibles > 0) return periodo ? `${periodo} gratis para los primeros ${cupo.limite}` : null
  const mes = textoPrimerMesGratis(cupo.diasGratisSinCupo)
  if (!mes) return null
  return periodo ? `${mes}. Los ${cupo.limite} cupos de ${periodo} gratis ya se ocuparon.` : `${mes}.`
}

/**
 * El trial solo se anuncia en la tarjeta de Emprendedor de quien lo tiene o lo espera (TRIAL o PENDIENTE_CUPO), nunca a
 * quien ya paga o está en otro plan: no se promete gratis a quien no lo tendría.
 */
export function mostrarTrialEmprendedor(planActualApi: string, estadoPlan: string | null | undefined): boolean {
  return planActualApi.toUpperCase() === 'EMPRENDEDOR' && (estadoPlan === 'TRIAL' || estadoPlan === 'PENDIENTE_CUPO')
}
