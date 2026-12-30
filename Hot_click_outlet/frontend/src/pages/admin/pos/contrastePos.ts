import { readFileSync } from 'node:fs'

const TOKENS = readFileSync(new URL('../../../styles/hotclick-tokens.css', import.meta.url), 'utf8')

export function token(nombre: string, ocurrencia: 'primera' | 'ultima'): string {
  const todas = [...TOKENS.matchAll(new RegExp(`--${nombre}:\\s*(#[0-9A-Fa-f]{6})`, 'g'))]
  const m = ocurrencia === 'primera' ? todas[0] : todas[todas.length - 1]
  if (!m) throw new Error(`Falta el token --${nombre}`)
  return m[1]
}
