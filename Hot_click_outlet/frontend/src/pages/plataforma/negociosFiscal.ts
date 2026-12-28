export type EstadoFiscal = 'carga' | 'listo' | 'error'
export type EstadoLista = 'carga' | 'listo' | 'error'

export type FiscalInfo = { verif: string | null; duplicada: boolean }

export function leerFiscal(data: unknown): Map<string, FiscalInfo> {
  const lista = Array.isArray(data) ? data : Array.isArray((data as { data?: unknown })?.data) ? (data as { data: unknown[] }).data : []
  const mapa = new Map<string, FiscalInfo>()
  for (const f of lista as Array<Record<string, unknown>>) {
    if (!f || typeof f !== 'object' || f.empresaId == null) continue
    mapa.set(String(f.empresaId), { verif: typeof f.verifAuto === 'string' ? f.verifAuto : null, duplicada: f.cedulaDuplicada === true })
  }
  return mapa
}

export function textoFiscal(estado: EstadoFiscal, cantidad: number): string {
  if (estado === 'carga') return '…'
  if (estado === 'error') return '—'
  return String(cantidad)
}

export type AvisoLista = 'carga' | 'error' | 'fiscal' | 'vacio-busqueda' | 'vacio' | 'sin-aviso'

export function avisoLista(opciones: {
  estadoLista: EstadoLista
  estadoFiscal: EstadoFiscal
  soloFiscal: boolean
  visibles: number
  consulta: string
}): AvisoLista {
  if (opciones.estadoLista === 'carga') return 'carga'
  if (opciones.estadoLista === 'error') return 'error'
  if (opciones.soloFiscal && opciones.estadoFiscal !== 'listo') return 'fiscal'
  if (opciones.visibles > 0) return 'sin-aviso'
  if (opciones.consulta.trim() !== '') return 'vacio-busqueda'
  return 'vacio'
}
