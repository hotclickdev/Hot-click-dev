/** Matemática de mapa (Web Mercator, teselas de 256 px de OpenStreetMap) para poner el pin con un clic. */

export const TAM_TESELA = 256
export const ZOOM_MIN = 6
export const ZOOM_MAX = 18
/** Centro de Costa Rica, para cuando todavía no hay pin. */
export const CENTRO_CR = { latitud: 9.9, longitud: -84.1 }
export const ZOOM_INICIAL_CR = 8
export const ZOOM_CON_PIN = 16

const LAT_MAX = 85.0511287798

export type Punto = { latitud: number; longitud: number }
export type PixelMundo = { x: number; y: number }

function tamMundo(zoom: number): number {
  return TAM_TESELA * 2 ** zoom
}

/** Coordenada → píxel en el mundo completo a ese zoom. */
export function aPixelMundo(p: Punto, zoom: number): PixelMundo {
  const tam = tamMundo(zoom)
  const lat = Math.max(-LAT_MAX, Math.min(LAT_MAX, p.latitud))
  const rad = (lat * Math.PI) / 180
  return {
    x: ((p.longitud + 180) / 360) * tam,
    y: ((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2) * tam,
  }
}

/** Píxel en el mundo completo a ese zoom → coordenada. */
export function dePixelMundo(px: PixelMundo, zoom: number): Punto {
  const tam = tamMundo(zoom)
  const n = Math.PI - (2 * Math.PI * px.y) / tam
  return {
    latitud: (180 / Math.PI) * Math.atan(Math.sinh(n)),
    longitud: (px.x / tam) * 360 - 180,
  }
}

/** Coordenada del punto (x, y) de un visor de `ancho` × `alto` centrado en `centro`. */
export function puntoEnVisor(centro: Punto, zoom: number, ancho: number, alto: number, x: number, y: number): Punto {
  const c = aPixelMundo(centro, zoom)
  return dePixelMundo({ x: c.x - ancho / 2 + x, y: c.y - alto / 2 + y }, zoom)
}

/** Posición en el visor (px desde su esquina superior izquierda) de una coordenada. */
export function posicionEnVisor(centro: Punto, zoom: number, ancho: number, alto: number, p: Punto): { x: number; y: number } {
  const c = aPixelMundo(centro, zoom)
  const q = aPixelMundo(p, zoom)
  return { x: q.x - c.x + ancho / 2, y: q.y - c.y + alto / 2 }
}

export type Tesela = { x: number; y: number; z: number; izquierda: number; arriba: number }

/** Teselas que cubren el visor. `x` se envuelve en el mundo; `y` fuera de rango se descarta. */
export function teselasVisibles(centro: Punto, zoom: number, ancho: number, alto: number): Tesela[] {
  const c = aPixelMundo(centro, zoom)
  const origenX = c.x - ancho / 2
  const origenY = c.y - alto / 2
  const n = 2 ** zoom
  const desdeX = Math.floor(origenX / TAM_TESELA)
  const hastaX = Math.floor((origenX + ancho) / TAM_TESELA)
  const desdeY = Math.floor(origenY / TAM_TESELA)
  const hastaY = Math.floor((origenY + alto) / TAM_TESELA)
  const lista: Tesela[] = []
  for (let ty = desdeY; ty <= hastaY; ty++) {
    if (ty < 0 || ty >= n) continue
    for (let tx = desdeX; tx <= hastaX; tx++) {
      lista.push({
        x: ((tx % n) + n) % n,
        y: ty,
        z: zoom,
        izquierda: Math.round(tx * TAM_TESELA - origenX),
        arriba: Math.round(ty * TAM_TESELA - origenY),
      })
    }
  }
  return lista
}

export function urlTesela(t: Pick<Tesela, 'x' | 'y' | 'z'>): string {
  return `https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png`
}

/** Seis decimales (~10 cm), como el resto de pines. */
export function redondearPunto(p: Punto): Punto {
  const r = (n: number) => Math.round(n * 1e6) / 1e6
  return { latitud: r(p.latitud), longitud: r(p.longitud) }
}
