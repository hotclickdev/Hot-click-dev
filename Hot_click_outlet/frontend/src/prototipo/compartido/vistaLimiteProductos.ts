/** Estado del contador «3 de 5 productos» frente al límite del plan (P1-7). */
export type EstadoContador = 'ok' | 'cerca' | 'limite' | 'sobre' | 'sinLimite'

export type VistaContador = {
  /** «3 de 5 productos», o «12 productos · sin límite en tu plan». */
  texto: string
  estado: EstadoContador
  /** 0–100 para la barra; null si el plan no tiene tope. */
  porcentaje: number | null
  /** Frase de ayuda cuando conviene avisar; null si no hace falta. */
  aviso: string | null
}

const sustantivo = (n: number) => (n === 1 ? 'producto' : 'productos')

/**
 * `uso` = productos activos del negocio (el mismo conteo con el que el servidor frena la creación); `max` = tope del
 * plan, -1 si no tiene. Los límites solo frenan crear: si ya hay más de los que incluye el plan se conservan todos.
 */
export function vistaContadorProductos(uso: number, max: number): VistaContador {
  const u = Math.max(0, Math.trunc(uso))
  if (max < 0) {
    return { texto: `${u} ${sustantivo(u)} · sin límite en tu plan`, estado: 'sinLimite', porcentaje: null, aviso: null }
  }
  const porcentaje = max === 0 ? 100 : Math.min(100, Math.round((u / max) * 100))
  const texto = `${u} de ${max} ${sustantivo(max)}`
  if (u > max) {
    return {
      texto, estado: 'sobre', porcentaje,
      aviso: 'Tenés más productos de los que incluye tu plan. Los conservás todos, pero para crear más tenés que mejorar tu plan.',
    }
  }
  if (u === max) {
    return { texto, estado: 'limite', porcentaje, aviso: 'Llegaste al límite de productos de tu plan. Para publicar más, mejorá tu plan.' }
  }
  if (porcentaje >= 80) {
    const quedan = max - u
    return {
      texto, estado: 'cerca', porcentaje,
      aviso: quedan === 1 ? 'Te queda 1 producto disponible en tu plan.' : `Te quedan ${quedan} productos disponibles en tu plan.`,
    }
  }
  return { texto, estado: 'ok', porcentaje, aviso: null }
}
