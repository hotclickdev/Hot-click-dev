import type { Celda } from './tipos'

const SOLO_MILES = /^\d{1,3}([.,])\d{3}(\1\d{3})*$/

/** Parte decimal separada por el último `.` o `,`; lo anterior son miles. Devuelve null si los miles están mal. */
function conDecimales(texto: string): number | null {
  const corte = Math.max(texto.lastIndexOf('.'), texto.lastIndexOf(','))
  const entero = texto.slice(0, corte)
  const decimales = texto.slice(corte + 1)
  if (!/^\d+$/.test(decimales)) return null
  if (/^\d*$/.test(entero)) return Number(`${entero || '0'}.${decimales}`)
  // Los miles usan el otro separador: «1.500,50» o «1,500.50».
  if (!SOLO_MILES.test(entero) || entero.includes(texto[corte])) return null
  return Number(`${entero.replace(/[.,]/g, '')}.${decimales}`)
}

/**
 * Número escrito por una persona: acepta ₡, espacios, miles con punto, coma o espacio y decimales con coma o punto.
 * Un solo separador seguido de tres dígitos («1.500», «1,500») son miles, que es como se escriben los colones.
 * Devuelve null si no se entiende; nunca adivina.
 */
export function leerNumero(celda: Celda): number | null {
  if (typeof celda === 'number') return Number.isFinite(celda) ? celda : null
  // «₡» no existe en Windows-1252: Excel lo guarda como «?» al exportar a CSV.
  const limpio = celda.replace(/₡|¢|CRC|\s/gi, '').replace(/^\?/, '')
  const negativo = limpio.startsWith('-')
  const texto = negativo ? limpio.slice(1) : limpio
  if (!/^[\d.,]+$/.test(texto) || !/\d/.test(texto)) return null

  let valor: number | null
  if (/^\d+$/.test(texto)) valor = Number(texto)
  else if (SOLO_MILES.test(texto) && !/^0[.,]/.test(texto)) valor = Number(texto.replace(/[.,]/g, ''))
  else valor = conDecimales(texto)

  if (valor === null) return null
  return negativo ? -valor : valor
}
