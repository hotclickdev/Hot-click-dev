import { campoLista, texto, type Fila } from './normalizar'

export type LineaComisionEfectivo = {
  empresaId: string
  nombre: string
  plan: string
  canal: 'CAJA' | 'RETIRO'
  ventas: number
  base: number
  porcentaje: number
  comision: number
}

export type ComisionEfectivo = { ventas: number; base: number; comision: number; lineas: LineaComisionEfectivo[] }

function numero(valor: unknown): number {
  const n = Number(valor)
  return Number.isFinite(n) ? n : 0
}

function lineaDe(fila: Fila): LineaComisionEfectivo {
  const empresaId = texto(fila.empresaId)
  return {
    empresaId,
    nombre: texto(fila.nombre, `#${empresaId}`),
    plan: texto(fila.plan),
    canal: fila.canal === 'RETIRO' ? 'RETIRO' : 'CAJA',
    ventas: numero(fila.ventas),
    base: numero(fila.base),
    porcentaje: numero(fila.porcentaje),
    comision: numero(fila.comision),
  }
}

/** Acepta la respuesta con o sin el sobre `{ data }`; sin líneas válidas devuelve null. */
export function leerComisionEfectivo(respuesta: unknown): ComisionEfectivo | null {
  const sobre = respuesta && typeof respuesta === 'object' ? respuesta as Fila : {}
  const datos = (sobre.data && typeof sobre.data === 'object' ? sobre.data : sobre) as Fila
  if (!Array.isArray(datos.lineas)) return null
  return {
    ventas: numero(datos.ventas),
    base: numero(datos.base),
    comision: numero(datos.comision),
    lineas: campoLista(datos, 'lineas').map(lineaDe),
  }
}

/** Mes en curso en Costa Rica, `AAAA-MM`. */
export function mesActual(ahora: Date = new Date()): string {
  return ahora.toLocaleDateString('en-CA', { timeZone: 'America/Costa_Rica' }).slice(0, 7)
}

/** `2026-02` → del 1 al 28 de febrero. */
export function rangoDelMes(mes: string): { desde: string; hasta: string } {
  const [anio, m] = mes.split('-').map(Number)
  const ultimo = new Date(Date.UTC(anio, m, 0)).getUTCDate()
  return { desde: `${mes}-01`, hasta: `${mes}-${String(ultimo).padStart(2, '0')}` }
}
