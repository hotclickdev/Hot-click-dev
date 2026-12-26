/**
 * Texturas SVG propias de los temas de tienda. Cada una es un azulejo que se repite; el color sale de la paleta del
 * tema (constantes del código), nunca de texto escrito por el negocio.
 */
type Patron = { ancho: number; alto: number; dibujo: (color: string) => string }

const trazo = (color: string, d: string, grosor = 2) =>
  `<path d="${d}" fill="none" stroke="${color}" stroke-width="${grosor}" stroke-linecap="round" stroke-linejoin="round"/>`
const relleno = (color: string, d: string) => `<path d="${d}" fill="${color}"/>`
const punto = (color: string, x: number, y: number, r: number) => `<circle cx="${x}" cy="${y}" r="${r}" fill="${color}"/>`
const aro = (color: string, x: number, y: number, r: number, grosor = 2) =>
  `<circle cx="${x}" cy="${y}" r="${r}" fill="none" stroke="${color}" stroke-width="${grosor}"/>`
const caja = (color: string, x: number, y: number, w: number, h: number) =>
  `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${color}"/>`

const grano = (c: string, x: number, y: number, giro: number) =>
  `<g transform="translate(${x} ${y}) rotate(${giro})"><ellipse rx="7" ry="10" fill="none" stroke="${c}" stroke-width="2"/>${trazo(c, 'M0-9C4-3-4 3 0 9')}</g>`
const huella = (c: string, x: number, y: number, giro: number) =>
  `<g transform="translate(${x} ${y}) rotate(${giro})" fill="${c}"><ellipse cy="5" rx="7" ry="6"/><circle cx="-8" cy="-3" r="3"/><circle cx="-3" cy="-8" r="3"/><circle cx="3" cy="-8" r="3"/><circle cx="8" cy="-3" r="3"/></g>`
const flor = (c: string, x: number, y: number, r: number) =>
  `<g transform="translate(${x} ${y})" fill="none" stroke="${c}" stroke-width="2">${[0, 72, 144, 216, 288]
    .map((a) => `<ellipse cy="${-r}" rx="${r * 0.55}" ry="${r * 0.8}" transform="rotate(${a})"/>`).join('')}<circle r="${r * 0.3}"/></g>`

export const PATRONES = {
  granos: { ancho: 72, alto: 72, dibujo: (c) => grano(c, 18, 18, 30) + grano(c, 54, 50, -40) },
  toldo: { ancho: 48, alto: 48, dibujo: (c) => caja(c, 0, 0, 24, 48) },
  hilo: { ancho: 120, alto: 8, dibujo: (c) => caja(c, 0, 0, 120, 1) },
  ladrillo: { ancho: 64, alto: 40, dibujo: (c) => trazo(c, 'M0 1H64M0 21H64M16 1V21M48 21V41') },
  circuito: {
    ancho: 96, alto: 96,
    dibujo: (c) => trazo(c, 'M0 24H30L42 36V66M96 60H70L58 48V0M20 96V78L34 64') + aro(c, 42, 71, 5) + aro(c, 34, 60, 4) + punto(c, 70, 60, 3),
  },
  velocidad: { ancho: 60, alto: 60, dibujo: (c) => relleno(c, 'M0 60L60 0H36L0 36ZM60 60V36L36 60Z') },
  telar: {
    ancho: 48, alto: 60,
    dibujo: (c) => trazo(c, 'M0 12L12 0L24 12L36 0L48 12', 3) + relleno(c, 'M24 20L34 30L24 40L14 30Z') + trazo(c, 'M0 48L12 60L24 48L36 60L48 48', 3) + punto(c, 0, 30, 3) + punto(c, 48, 30, 3),
  },
  arcos: { ancho: 60, alto: 60, dibujo: (c) => aro(c, 30, 60, 28) + aro(c, 30, 60, 18) + aro(c, 30, 60, 8) },
  huellas: { ancho: 90, alto: 90, dibujo: (c) => huella(c, 24, 26, -20) + huella(c, 66, 68, 20) },
  facetas: { ancho: 80, alto: 80, dibujo: (c) => trazo(c, 'M40 0L80 40L40 80L0 40ZM40 0L56 40L40 80L24 40ZM0 40H80', 1) },
  rayos: { ancho: 80, alto: 80, dibujo: (c) => relleno(c, 'M46 6L22 44H38L32 74L60 32H42Z') },
  lomos: {
    ancho: 96, alto: 72,
    dibujo: (c) => trazo(c, 'M0 70H96M8 70V18H20V70M20 70V8H32V70M36 70L46 20L58 23L50 70M64 70V26H72V70M72 70V12H88V70M11 28H17M23 18H29M75 24H85'),
  },
  placa: {
    ancho: 40, alto: 40,
    dibujo: (c) => `<g fill="${c}"><rect x="7" y="2" width="6" height="18" rx="3" transform="rotate(45 10 11)"/><rect x="27" y="22" width="6" height="18" rx="3" transform="rotate(45 30 31)"/><rect x="27" y="2" width="6" height="18" rx="3" transform="rotate(-45 30 11)"/><rect x="7" y="22" width="6" height="18" rx="3" transform="rotate(-45 10 31)"/></g>`,
  },
  petalos: { ancho: 110, alto: 110, dibujo: (c) => flor(c, 30, 32, 13) + flor(c, 82, 84, 9) + trazo(c, 'M72 20Q82 10 92 20Q82 30 72 20') },
  bloques: {
    ancho: 96, alto: 96,
    dibujo: (c) => caja(c, 8, 8, 22, 22) + punto(c, 68, 22, 12) + relleno(c, 'M20 60L34 86H6Z') + trazo(c, 'M58 74Q66 60 74 74T90 74', 5),
  },
  mantel: { ancho: 40, alto: 40, dibujo: (c) => caja(c, 0, 0, 20, 20) + caja(c, 20, 20, 20, 20) },
  chispas: {
    ancho: 80, alto: 80,
    dibujo: (c) => trazo(c, 'M10 14L18 20M48 8L44 18M66 34L74 30M28 42L38 42M12 66L16 56M52 62L60 70', 5),
  },
  barriles: { ancho: 64, alto: 64, dibujo: (c) => aro(c, 32, 32, 26) + aro(c, 32, 32, 21, 1) + trazo(c, 'M18 13V51M32 11V53M46 13V51', 1) },
  hojas: { ancho: 80, alto: 80, dibujo: (c) => trazo(c, 'M12 34Q12 12 36 10Q36 34 12 34ZM12 34L28 18M46 72Q46 50 70 48Q70 72 46 72ZM46 72L62 56') },
  terrazo: {
    ancho: 100, alto: 100,
    dibujo: (c) => relleno(c, 'M10 12L26 8L30 20L16 26ZM62 18L74 12L82 24L70 30ZM38 46L50 42L54 54L42 60ZM78 62L92 60L88 76L76 74ZM14 74L24 66L34 76L22 88Z'),
  },
  nubes: { ancho: 120, alto: 80, dibujo: (c) => relleno(c, 'M18 40a10 10 0 0 1 4-19a14 14 0 0 1 26-2a11 11 0 0 1 6 21ZM76 74a8 8 0 0 1 3-15a11 11 0 0 1 21-1a8 8 0 0 1 4 16Z') },
  surcos: { ancho: 120, alto: 120, dibujo: (c) => [14, 24, 34, 44, 54].map((r) => aro(c, 60, 60, r, 1)).join('') },
  marcos: { ancho: 120, alto: 120, dibujo: (c) => trazo(c, 'M12 12H52V72H12ZM68 40H108V80H68Z', 1) },
  tablero: { ancho: 32, alto: 32, dibujo: (c) => caja(c, 0, 0, 8, 8) + caja(c, 16, 0, 8, 8) + caja(c, 8, 8, 8, 8) + caja(c, 24, 8, 8, 8) },
  renglones: { ancho: 120, alto: 28, dibujo: (c) => caja(c, 0, 27, 120, 1) },
  topografico: {
    ancho: 160, alto: 120,
    dibujo: (c) => trazo(c, 'M0 20Q40 0 80 20T160 20M0 40Q40 20 80 40T160 40M0 60Q40 34 80 60T160 60M0 84Q40 64 80 84T160 84M0 106Q40 90 80 106T160 106', 1.5),
  },
  confeti: {
    ancho: 90, alto: 90,
    dibujo: (c) => caja(c, 10, 12, 8, 14) + punto(c, 46, 16, 5) + relleno(c, 'M74 10L82 24H66Z') + trazo(c, 'M12 56Q20 46 28 56T44 56', 4) + caja(c, 62, 50, 14, 7) + punto(c, 28, 80, 4) + aro(c, 72, 78, 6, 3),
  },
  ondas: { ancho: 80, alto: 24, dibujo: (c) => trazo(c, 'M0 12Q20 0 40 12T80 12', 2) },
} satisfies Record<string, Patron>

export type ClavePatron = keyof typeof PATRONES

/** Azulejo como `url("data:…")` para `background-image` (la CSP ya permite `img-src data:`). */
export function urlPatron(clave: ClavePatron, color: string): string {
  const { ancho, alto, dibujo } = PATRONES[clave] as Patron
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${ancho}" height="${alto}" viewBox="0 0 ${ancho} ${alto}">${dibujo(color)}</svg>`
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`
}
