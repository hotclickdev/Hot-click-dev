import { COLORES_POR_DEFECTO as COLORES_TIENDA_POR_DEFECTO } from '@/pages/tienda/tiendaTheme'
import { razonContraste, textoLegibleSobre } from '@/utils/contraste'

/** Los tres colores de marca que ya guarda la empresa (`colorPrimario`, `colorSecundario`, `colorAcento`). */
export type ColoresMarca = { colorPrimario: string; colorSecundario: string; colorAcento: string }
export type ClaveColor = keyof ColoresMarca
export const CLAVES_COLOR: readonly ClaveColor[] = ['colorPrimario', 'colorSecundario', 'colorAcento']

/** Predeterminados de la tienda (los de `Empresa.java`): quien no toca nada ve lo mismo que hasta ahora. */
export const COLORES_POR_DEFECTO: ColoresMarca = { ...COLORES_TIENDA_POR_DEFECTO }

const HEX_COMPLETO = /^#[0-9A-F]{6}$/

/** `#RRGGBB` en mayúsculas, o `null` si no es un color válido. El `#` es opcional; `#RGB` no vale (se escribiría a medias). */
export function normalizarHex(valor: string): string | null {
  const completo = `#${valor.trim().replace(/^#/, '').toUpperCase()}`
  return HEX_COMPLETO.test(completo) ? completo : null
}

export function esHexValido(valor: string): boolean {
  return normalizarHex(valor) !== null
}

/** Mínimo WCAG AA para texto normal. */
export const CONTRASTE_AA = 4.5

export type TextoSobreColor = {
  /** Color del texto que se usa sobre este color: el blanco si se lee, si no el oscuro o el negro. */
  texto: string
  razon: number
  /** `true` si el blanco no llega a AA y se cambió a un texto oscuro. */
  ajustado: boolean
}

/** Texto que se lee (AA) sobre `color`. La tienda hace lo mismo (`textoLegibleSobre`), así que lo que se ve aquí es lo que se publica. */
export function textoSobreColor(color: string): TextoSobreColor | null {
  const hex = normalizarHex(color)
  if (!hex) return null
  const texto = textoLegibleSobre(hex)
  const razon = razonContraste(texto, hex) ?? 0
  return { texto, razon, ajustado: texto.toUpperCase() !== '#FFFFFF' }
}

export type PaletaSugerida = { id: string } & ColoresMarca

/**
 * Paletas sugeridas, sobrias (tonos apagados). La primera es la de HotClick, el predeterminado.
 * Los nombres están en i18n: `aparienciaTienda.colores.paletas.<id>`.
 */
export const PALETAS_SUGERIDAS: readonly PaletaSugerida[] = [
  { id: 'hotclick', ...COLORES_POR_DEFECTO },
  { id: 'grafito', colorPrimario: '#374151', colorSecundario: '#1F2937', colorAcento: '#475569' },
  { id: 'oceano', colorPrimario: '#1E5A7A', colorSecundario: '#17324D', colorAcento: '#2B6C8F' },
  { id: 'bosque', colorPrimario: '#2F6B4F', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' },
  { id: 'arena', colorPrimario: '#8A6B4B', colorSecundario: '#4A3B2E', colorAcento: '#9C7A52' },
  { id: 'vino', colorPrimario: '#7A2E3A', colorSecundario: '#3E1A22', colorAcento: '#8F3B49' },
  { id: 'pizarra', colorPrimario: '#4A5568', colorSecundario: '#2D3748', colorAcento: '#5B6B85' },
  { id: 'oliva', colorPrimario: '#6B7A3A', colorSecundario: '#3A4220', colorAcento: '#7A8A44' },
  { id: 'terracota', colorPrimario: '#B5593B', colorSecundario: '#5A2E20', colorAcento: '#C06A4A' },
  { id: 'lavanda', colorPrimario: '#6B5B95', colorSecundario: '#3B3158', colorAcento: '#7A6AA8' },
  { id: 'petroleo', colorPrimario: '#1F6F74', colorSecundario: '#123F42', colorAcento: '#2A8288' },
]

/** Aplicar una paleta devuelve sus tres colores tal cual. */
export function aplicarPaleta(paleta: PaletaSugerida): ColoresMarca {
  return { colorPrimario: paleta.colorPrimario, colorSecundario: paleta.colorSecundario, colorAcento: paleta.colorAcento }
}

/** Id de la paleta sugerida que coincide con los colores, o `null` si son colores propios. */
export function paletaActiva(colores: ColoresMarca): string | null {
  const igual = (a: string, b: string) => a.toUpperCase() === b.toUpperCase()
  return PALETAS_SUGERIDAS.find((p) => CLAVES_COLOR.every((k) => igual(p[k], colores[k])))?.id ?? null
}

/** Colores del borrador con los hex escritos válidos; los inválidos quedan como estaban en `base`. */
export function coloresValidos(escritos: ColoresMarca, base: ColoresMarca): ColoresMarca {
  const pick = (k: ClaveColor) => normalizarHex(escritos[k]) ?? base[k]
  return { colorPrimario: pick('colorPrimario'), colorSecundario: pick('colorSecundario'), colorAcento: pick('colorAcento') }
}
