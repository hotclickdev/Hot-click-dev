import { useState } from 'react'

export type EstadoRebote = { valor: number; golpes: number }

/** Suma un golpe solo cuando el valor sube (agregar al pedido); bajar o quedarse igual no anima. */
export function siguienteRebote(previo: EstadoRebote, valor: number): EstadoRebote {
  if (valor === previo.valor) return previo
  return { valor, golpes: valor > previo.valor ? previo.golpes + 1 : previo.golpes }
}

/**
 * Pequeño rebote del contador del pedido al agregar. Devuelve `key` (para reiniciar la animación) y la clase
 * `hc-rebote` solo después del primer aumento: al cargar la página no se anima. Sin movimiento lo corta `index.css`.
 */
export function useRebote(valor: number, clase = 'hc-rebote'): { key: number; className: string } {
  const [estado, setEstado] = useState<EstadoRebote>({ valor, golpes: 0 })
  const siguiente = siguienteRebote(estado, valor)
  if (siguiente !== estado) setEstado(siguiente)
  return { key: siguiente.golpes, className: siguiente.golpes > 0 ? clase : '' }
}
