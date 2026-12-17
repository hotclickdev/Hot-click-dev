/** Contraste WCAG 2.x entre colores hex (#RGB o #RRGGBB). Sin dependencias. */

const HEX = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i

function canales(hex: string): [number, number, number] | null {
  const limpio = hex.trim()
  if (!HEX.test(limpio)) return null
  const h = limpio.slice(1)
  const c = h.length === 3 ? h.split('').map((x) => x + x).join('') : h
  return [0, 2, 4].map((i) => parseInt(c.slice(i, i + 2), 16)) as [number, number, number]
}

/** Luminancia relativa (0 = negro, 1 = blanco); `null` si el color no es un hex válido. */
export function luminanciaRelativa(hex: string): number | null {
  const rgb = canales(hex)
  if (!rgb) return null
  const [r, g, b] = rgb.map((v) => {
    const s = v / 255
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** Razón de contraste (1 a 21); `null` si alguno de los colores no es un hex válido. */
export function razonContraste(a: string, b: string): number | null {
  const la = luminanciaRelativa(a)
  const lb = luminanciaRelativa(b)
  if (la === null || lb === null) return null
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05)
}

/** `true` si `color` sobre cada uno de los `fondos` llega a `minimo` (4,5 = texto normal AA). */
export function cumpleContraste(color: string, fondos: readonly string[], minimo = 4.5): boolean {
  return fondos.every((fondo) => {
    const razon = razonContraste(color, fondo)
    return razon !== null && razon >= minimo
  })
}

/** Fondo claro (para decidir si un tema de tienda necesita texto oscuro aunque la app esté en modo oscuro). */
export function esColorClaro(hex: string): boolean {
  const l = luminanciaRelativa(hex)
  return l !== null && l > 0.4
}
