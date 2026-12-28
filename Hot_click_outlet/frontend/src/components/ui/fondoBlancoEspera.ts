import { claveErrorFondoBlanco, codigoDeError, type EstadoFondoBlanco } from './fondoBlanco'

export type ResultadoEspera =
  | { tipo: 'listo'; imagen: string }
  | { tipo: 'error'; clave: string }
  | { tipo: 'cancelado' }

/** Cortes de red o caídas del servidor (5xx) que sí valen la pena reintentar. */
const MAX_FALLOS_SEGUIDOS = 5

function esFalloReintentable(err: unknown): boolean {
  const estado = (err as { response?: { status?: number } } | null)?.response?.status
  return estado === undefined || estado >= 500
}

/**
 * Consulta el estado hasta `intentos` veces, con `pausa` entre cada una. Tolera hasta
 * `fallos` fallos seguidos de red o 5xx; una respuesta buena vuelve la cuenta a cero.
 * Un 4xx o un estado ERROR del servidor termina de inmediato.
 */
export async function esperarFondoBlanco(
  consultar: () => Promise<EstadoFondoBlanco>,
  pausa: (intento: number) => Promise<void>,
  opciones: { cancelado?: () => boolean; intentos?: number; fallos?: number } = {},
): Promise<ResultadoEspera> {
  const tope = opciones.intentos ?? 70
  const fallosPermitidos = opciones.fallos ?? MAX_FALLOS_SEGUIDOS
  let fallosSeguidos = 0
  for (let intento = 0; intento < tope; intento++) {
    if (opciones.cancelado?.()) return { tipo: 'cancelado' }
    await pausa(intento)
    if (opciones.cancelado?.()) return { tipo: 'cancelado' }
    let s: EstadoFondoBlanco
    try {
      s = await consultar()
      if (opciones.cancelado?.()) return { tipo: 'cancelado' }
    } catch (err: unknown) {
      if (opciones.cancelado?.()) return { tipo: 'cancelado' }
      if (!esFalloReintentable(err)) {
        return { tipo: 'error', clave: claveErrorFondoBlanco(codigoDeError(err)) }
      }
      fallosSeguidos++
      if (fallosSeguidos > fallosPermitidos) return { tipo: 'error', clave: 'fondoBlancoError' }
      continue
    }
    fallosSeguidos = 0
    if (s.estado === 'LISTO' && s.imagen) return { tipo: 'listo', imagen: s.imagen }
    if (s.estado === 'ERROR') return { tipo: 'error', clave: claveErrorFondoBlanco(s.codigo) }
  }
  if (opciones.cancelado?.()) return { tipo: 'cancelado' }
  return { tipo: 'error', clave: 'fondoBlancoNoDisponible' }
}
