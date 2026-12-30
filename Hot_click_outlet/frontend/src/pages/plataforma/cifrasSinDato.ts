import { formatPrice } from '@/utils/format'
import { cifra } from './textos'

/*
 * Cero no es lo mismo que «no hay dato»: mientras carga o si el API falló se muestra
 * «—» o un aviso, nunca un 0 que parezca realidad. Un 0 verdadero sí se dibuja.
 */

export type EstadoDato = 'carga' | 'sinDato' | 'conDato'

/** Cifra de un resumen: «—» mientras carga o si el dato no llegó; con respuesta, la cifra real. */
export function cifraResumen(valor: number | null | undefined, cargando: boolean): string {
  if (cargando) return '—'
  return typeof valor === 'number' && Number.isFinite(valor) ? cifra(valor) : '—'
}

export type Punto = { etiqueta: string; valor: number; tono?: 'azul' | 'rojo' | 'verde' }

/**
 * Serie de una gráfica del pulso: «carga» mientras el pulso no llega, «sinDato» si falló
 * el embudo (algún campo en null) y «conDato» con los valores reales, incluido un 0.
 */
export function serieConDato(
  puntos: Array<{ etiqueta: string; valor: number | null | undefined; tono?: 'azul' | 'rojo' | 'verde' }>,
  cargando: boolean,
): { estado: EstadoDato; serie: Punto[] } {
  if (cargando) return { estado: 'carga', serie: [] }
  if (puntos.some((punto) => punto.valor == null)) return { estado: 'sinDato', serie: [] }
  return {
    estado: 'conDato',
    serie: puntos.map(({ etiqueta, valor, tono }) =>
      tono ? { etiqueta, valor: valor as number, tono } : { etiqueta, valor: valor as number },
    ),
  }
}

/** Ingresos del ranking con ₡; si el servidor no mandó un número, «—» (formatPrice no inventa). */
export function montoIngresos(valor: unknown): string {
  return typeof valor === 'number' && Number.isFinite(valor) ? formatPrice(valor) : '—'
}
