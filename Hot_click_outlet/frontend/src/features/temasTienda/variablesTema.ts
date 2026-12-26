import type { CSSProperties } from 'react'
import { cumpleContraste, textoLegibleSobre } from '@/utils/contraste'
import { urlPatron } from './patrones'
import type { Fuente, Paleta, TemaPerfil } from './temas'

const FUENTES: Record<Fuente, string> = {
  sora: 'var(--font-display)',
  public: 'var(--font-sans)',
  mono: 'var(--font-mono)',
}

function canales(hex: string): [number, number, number] {
  const n = Number.parseInt(hex.slice(1), 16)
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255]
}

/** Mezcla `parte` (0 a 1) de `encima` sobre `base`, igual que una capa con esa opacidad. */
export function mezclar(base: string, encima: string, parte: number): string {
  const a = canales(base)
  const b = canales(encima)
  return `#${a.map((v, i) => Math.round(v + (b[i] - v) * parte).toString(16).padStart(2, '0')).join('')}`.toUpperCase()
}

/**
 * Trama más marcada (hasta `maximo`) que deja leer todos los `textos` encima. El texto puede caer justo sobre el trazo,
 * así que el trazo cuenta como fondo.
 */
function trama(fondo: string, tinta: string, textos: readonly string[], maximo: number): string {
  for (let parte = maximo; parte > 0; parte -= 0.01) {
    const color = mezclar(fondo, tinta, parte)
    if (textos.every((t) => cumpleContraste(t, [color]))) return color
  }
  return fondo
}

/** Colores que se calculan a partir de la paleta. */
export function coloresDerivados(paleta: Paleta) {
  const portadaTexto = textoLegibleSobre(paleta.portada, paleta.texto)
  return {
    acentoTexto: textoLegibleSobre(paleta.acento),
    portadaTexto,
    tramaPagina: trama(paleta.bg, paleta.acento, [paleta.texto, paleta.sub], 0.12),
    tramaPortada: trama(paleta.portada, portadaTexto, [portadaTexto], 0.22),
  }
}

/**
 * Opacidad mínima del velo (color de fondo del tema) sobre la foto del negocio para que `texto` cumpla 4,5:1 con
 * cualquier foto: se prueba contra los dos extremos posibles, un píxel negro y uno blanco.
 */
export function opacidadVelo(bg: string, texto: string): number {
  for (let parte = 0.5; parte < 1; parte += 0.01) {
    if (cumpleContraste(texto, [mezclar('#000000', bg, parte), mezclar('#FFFFFF', bg, parte)])) {
      // Margen para el redondeo del navegador.
      return Math.min(1, Math.round((parte + 0.02) * 100) / 100)
    }
  }
  return 1
}

function variablesDe(modo: 'c' | 'o', tema: TemaPerfil): Record<string, string> {
  const paleta = modo === 'c' ? tema.claro : tema.oscuro
  const d = coloresDerivados(paleta)
  const v: Record<string, string> = {
    bg: paleta.bg,
    sup: paleta.sup,
    borde: paleta.borde,
    texto: paleta.texto,
    sub: paleta.sub,
    acento: paleta.acento,
    'acento-texto': d.acentoTexto,
    portada: paleta.portada,
    'portada-texto': d.portadaTexto,
    'portada-trama': d.tramaPortada,
    'patron-pagina': tema.patronEnPagina ? urlPatron(tema.patron, d.tramaPagina) : 'none',
    'patron-portada': urlPatron(tema.patron, d.tramaPortada),
    velo: String(opacidadVelo(paleta.bg, paleta.texto)),
  }
  return Object.fromEntries(Object.entries(v).map(([k, valor]) => [`--tt-${modo}-${k}`, valor]))
}

/** Variables CSS del tema, en claro (`--tt-c-*`) y oscuro (`--tt-o-*`); `temasTienda.css` elige según `html.dark`. */
export function variablesTema(tema: TemaPerfil): CSSProperties {
  return {
    ...variablesDe('c', tema),
    ...variablesDe('o', tema),
    '--tt-fuente-titulo': FUENTES[tema.titulo.fuente],
    '--tt-fuente-texto': FUENTES[tema.texto],
    '--tt-peso': String(tema.titulo.peso),
    '--tt-mayus': tema.titulo.mayusculas ? 'uppercase' : 'none',
    '--tt-espaciado': tema.titulo.espaciado,
    '--tt-cursiva': tema.titulo.cursiva ? 'italic' : 'normal',
    '--tt-radio': tema.radio,
    '--tt-sombra': tema.sombra,
  } as CSSProperties
}
