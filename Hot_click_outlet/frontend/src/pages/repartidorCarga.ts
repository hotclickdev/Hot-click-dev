import { estadoHttp, type Parada } from '@/features/repartidor/rutasReparto'

const ENLACE_NO_DISPONIBLE = [401, 403, 404, 410]

export type DecisionCarga = 'invalido' | 'sinSenal' | 'fallo'

export function decidirCarga(error: unknown, habiaRuta: boolean): DecisionCarga {
  const codigo = estadoHttp(error)
  if (codigo !== undefined && ENLACE_NO_DISPONIBLE.includes(codigo)) return 'invalido'
  return habiaRuta ? 'sinSenal' : 'fallo'
}

export function paradasHechas(paradas: Pick<Parada, 'resultado'>[]): number {
  return paradas.filter((p) => p.resultado !== 'PENDIENTE').length
}
