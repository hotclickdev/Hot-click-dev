import type { PedidoMock } from './mock'

/**
 * Fechas de la lista de Pedidos en HORA DE COSTA RICA (UTC-6, sin horario de verano).
 *
 * `fechaCreacion` viaja sin zona («2026-12-26T15:26:00»): el backend la escribe con
 * `LocalDateTime.now(Constants.ZONA_CR)`, o sea que ya es la hora de pared de Costa Rica y se
 * lee tal cual, sin convertir. Si algún día llega con `Z` u offset, se pasa a hora de Costa Rica.
 * «Hoy» nunca se decide con la zona del navegador.
 */

export const ATAJOS_FECHA = ['todos', 'hoy', 'ayer', 'ultimos7', 'mes', 'mesPasado', 'rango'] as const
export type AtajoFecha = (typeof ATAJOS_FECHA)[number]

/** Día en formato `YYYY-MM-DD`. */
export type DiaIso = string

export type RangoFecha = Readonly<{ desde: DiaIso | null; hasta: DiaIso | null }>

export type FiltroFecha = Readonly<{ atajo: AtajoFecha; desde: DiaIso; hasta: DiaIso }>

export const SIN_FILTRO_FECHA: FiltroFecha = { atajo: 'todos', desde: '', hasta: '' }

/** Más de este número de pedidos descargados: la pantalla abre en «Últimos 7 días». */
export const UMBRAL_FILTRO_INICIAL = 50

const OFFSET_CR_MS = -6 * 3600 * 1000
const RE_ISO = /^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?/
const RE_ZONA = /(Z|[+-]\d{2}:?\d{2})$/i
const RE_DMY = /^(\d{2})\/(\d{2})\/(\d{4})$/

function dos(n: number): string {
  return String(n).padStart(2, '0')
}

function aIso(anio: number, mes: number, dia: number): DiaIso {
  return `${anio}-${dos(mes)}-${dos(dia)}`
}

function desdeIso(dia: DiaIso): { y: number; m: number; d: number } {
  const [y, m, d] = dia.split('-').map(Number)
  return { y, m, d }
}

/** Suma (o resta) días a un día `YYYY-MM-DD` sin depender de la zona local. */
export function sumarDias(dia: DiaIso, n: number): DiaIso {
  const { y, m, d } = desdeIso(dia)
  const f = new Date(Date.UTC(y, m - 1, d + n))
  return aIso(f.getUTCFullYear(), f.getUTCMonth() + 1, f.getUTCDate())
}

/** Día de hoy en Costa Rica a partir de un instante real. */
export function hoyCR(ahora: Date = new Date()): DiaIso {
  const f = new Date(ahora.getTime() + OFFSET_CR_MS)
  return aIso(f.getUTCFullYear(), f.getUTCMonth() + 1, f.getUTCDate())
}

function ultimoDiaDelMes(y: number, m: number): number {
  return new Date(Date.UTC(y, m, 0)).getUTCDate()
}

export type PartesFecha = Readonly<{ dia: DiaIso; hora: number | null; minuto: number | null }>

/**
 * Interpreta la fecha de un pedido como hora de pared de Costa Rica.
 * Acepta `YYYY-MM-DD[THH:mm[:ss]]` (con o sin zona) y `DD/MM/YYYY`. Devuelve `null` si no se entiende.
 */
export function partesFechaCR(valor: string | null | undefined): PartesFecha | null {
  const texto = (valor ?? '').trim()
  if (!texto) return null
  const dmy = RE_DMY.exec(texto)
  if (dmy) return { dia: aIso(Number(dmy[3]), Number(dmy[2]), Number(dmy[1])), hora: null, minuto: null }
  const iso = RE_ISO.exec(texto)
  if (!iso) return null
  if (RE_ZONA.test(texto) && iso[4] !== undefined) {
    const instante = new Date(texto)
    if (Number.isNaN(instante.getTime())) return null
    const f = new Date(instante.getTime() + OFFSET_CR_MS)
    return {
      dia: aIso(f.getUTCFullYear(), f.getUTCMonth() + 1, f.getUTCDate()),
      hora: f.getUTCHours(),
      minuto: f.getUTCMinutes(),
    }
  }
  return {
    dia: aIso(Number(iso[1]), Number(iso[2]), Number(iso[3])),
    hora: iso[4] === undefined ? null : Number(iso[4]),
    minuto: iso[5] === undefined ? null : Number(iso[5]),
  }
}

/** Rango (ambos días incluidos) de cada atajo, calculado con el «hoy» de Costa Rica. */
export function rangoDeAtajo(atajo: AtajoFecha, hoy: DiaIso, personalizado?: RangoFecha): RangoFecha {
  const { y, m } = desdeIso(hoy)
  switch (atajo) {
    case 'hoy':
      return { desde: hoy, hasta: hoy }
    case 'ayer': {
      const ayer = sumarDias(hoy, -1)
      return { desde: ayer, hasta: ayer }
    }
    case 'ultimos7':
      return { desde: sumarDias(hoy, -6), hasta: hoy }
    case 'mes':
      return { desde: aIso(y, m, 1), hasta: hoy }
    case 'mesPasado': {
      const anio = m === 1 ? y - 1 : y
      const mes = m === 1 ? 12 : m - 1
      return { desde: aIso(anio, mes, 1), hasta: aIso(anio, mes, ultimoDiaDelMes(anio, mes)) }
    }
    case 'rango': {
      const desde = personalizado?.desde || null
      const hasta = personalizado?.hasta || null
      // Si el negocio los puso al revés, se acomodan.
      if (desde && hasta && desde > hasta) return { desde: hasta, hasta: desde }
      return { desde, hasta }
    }
    default:
      return { desde: null, hasta: null }
  }
}

/** Rango efectivo de un filtro (`todos` no limita nada). */
export function rangoDeFiltro(filtro: FiltroFecha, hoy: DiaIso): RangoFecha {
  return rangoDeAtajo(filtro.atajo, hoy, { desde: filtro.desde || null, hasta: filtro.hasta || null })
}

export function hayFiltroFecha(filtro: FiltroFecha): boolean {
  if (filtro.atajo === 'todos') return false
  if (filtro.atajo === 'rango') return Boolean(filtro.desde || filtro.hasta)
  return true
}

/** Valor inicial según cuántos pedidos hay: «Últimos 7 días» si pasan de 50, si no «Todos». */
export function filtroFechaInicial(cantidadPedidos: number): FiltroFecha {
  return cantidadPedidos > UMBRAL_FILTRO_INICIAL
    ? { atajo: 'ultimos7', desde: '', hasta: '' }
    : SIN_FILTRO_FECHA
}

/** Deja los pedidos cuyo día (hora CR) cae dentro del rango; si hay rango, los sin fecha legible se excluyen. */
export function filtrarPorFecha(pedidos: PedidoMock[], rango: RangoFecha): PedidoMock[] {
  if (!rango.desde && !rango.hasta) return pedidos
  return pedidos.filter((p) => {
    const dia = partesFechaCR(p.fecha)?.dia
    if (!dia) return false
    if (rango.desde && dia < rango.desde) return false
    if (rango.hasta && dia > rango.hasta) return false
    return true
  })
}

export type ResumenPedidos = Readonly<{
  cantidad: number
  /** Pago confirmado (Pagado, En preparación, Enviado, Entregado…); sin cancelados ni por cobrar. */
  vendido: number
  /** Esperando pago o «paga al retirar»: dinero aún no cobrado. */
  porCobrarCantidad: number
  porCobrar: number
}>

/** Pedidos sin cobrar todavía (no suman a «vendido»). */
export function estaPorCobrar(p: Pick<PedidoMock, 'estado' | 'pagaAlRetirar'>): boolean {
  return p.estado === 'Esperando pago' || (p.estado === 'Pendiente' && Boolean(p.pagaAlRetirar))
}

export function resumirPedidos(pedidos: PedidoMock[]): ResumenPedidos {
  let vendido = 0
  let porCobrar = 0
  let porCobrarCantidad = 0
  for (const p of pedidos) {
    if (p.estado === 'Cancelado') continue
    const total = Number.isFinite(p.total) ? p.total : 0
    if (estaPorCobrar(p)) {
      porCobrar += total
      porCobrarCantidad += 1
    } else {
      vendido += total
    }
  }
  return { cantidad: pedidos.length, vendido, porCobrarCantidad, porCobrar }
}

export type GrupoDia = Readonly<{
  /** `null` = pedidos sin fecha legible. */
  dia: DiaIso | null
  pedidos: PedidoMock[]
  resumen: ResumenPedidos
}>

function claveOrden(p: PedidoMock): string {
  const f = partesFechaCR(p.fecha)
  if (!f) return ''
  return `${f.dia}T${dos(f.hora ?? 0)}:${dos(f.minuto ?? 0)}`
}

/** Agrupa por día (más reciente primero; dentro del día, la hora más reciente primero) con subtotal. */
export function agruparPorDia(pedidos: PedidoMock[]): GrupoDia[] {
  const ordenados = [...pedidos].sort((a, b) => {
    const ka = claveOrden(a)
    const kb = claveOrden(b)
    if (ka === kb) return 0
    if (!ka) return 1
    if (!kb) return -1
    return ka < kb ? 1 : -1
  })
  const grupos: { dia: DiaIso | null; pedidos: PedidoMock[] }[] = []
  for (const p of ordenados) {
    const dia = partesFechaCR(p.fecha)?.dia ?? null
    const ultimo = grupos[grupos.length - 1]
    if (ultimo && ultimo.dia === dia) ultimo.pedidos.push(p)
    else grupos.push({ dia, pedidos: [p] })
  }
  return grupos.map((g) => ({ ...g, resumen: resumirPedidos(g.pedidos) }))
}

export type EtiquetaDia = 'hoy' | 'ayer' | 'otro'

export function tipoDeDia(dia: DiaIso, hoy: DiaIso): EtiquetaDia {
  if (dia === hoy) return 'hoy'
  if (dia === sumarDias(hoy, -1)) return 'ayer'
  return 'otro'
}

/** Fecha larga en el idioma activo: «sábado, 26 de diciembre». */
export function fechaLargaDia(dia: DiaIso, idioma: string): string {
  const { y, m, d } = desdeIso(dia)
  return new Intl.DateTimeFormat(idioma, { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
    .format(new Date(Date.UTC(y, m - 1, d)))
}

/** Fecha corta: «26 dic 2026» (con año, para rangos) o «26 dic» (sin año, para la tarjeta). */
export function fechaCortaDia(dia: DiaIso, idioma: string, conAnio = true): string {
  const { y, m, d } = desdeIso(dia)
  return new Intl.DateTimeFormat(idioma, { day: 'numeric', month: 'short', ...(conAnio ? { year: 'numeric' as const } : {}), timeZone: 'UTC' })
    .format(new Date(Date.UTC(y, m - 1, d)))
}

/** Hora de pared de Costa Rica («3:26 p. m.»); `null` si el pedido no trae hora. */
export function horaPedido(valor: string, idioma: string): string | null {
  const f = partesFechaCR(valor)
  if (!f || f.hora === null || f.minuto === null) return null
  return new Intl.DateTimeFormat(idioma, { hour: 'numeric', minute: '2-digit', timeZone: 'UTC' })
    .format(new Date(Date.UTC(2000, 0, 1, f.hora, f.minuto)))
}
