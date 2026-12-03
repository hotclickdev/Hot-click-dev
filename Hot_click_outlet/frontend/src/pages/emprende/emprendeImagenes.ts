type FotoEmprende = {
  local: string
  fallback: string
  claveAlt: string
}

/** Fotos de comercios y ferias: archivo local primero, Unsplash de respaldo. */
export const FOTOS_EMPRENDE = {
  local: {
    local: '/emprende/local.jpg',
    fallback: 'https://images.unsplash.com/photo-1441986300917-64674bd600d8?w=800&q=80',
    claveAlt: 'emprende.fotoLocalAlt',
  },
  caja: {
    local: '/emprende/caja.jpg',
    fallback: 'https://images.unsplash.com/photo-1556740738-b6a63e27c4df?w=800&q=80',
    claveAlt: 'emprende.fotoCajaAlt',
  },
  tienda: {
    local: '/emprende/tienda.jpg',
    fallback: 'https://images.unsplash.com/photo-1441984904996-e0b6ba687e04?w=800&q=80',
    claveAlt: 'emprende.fotoTiendaAlt',
  },
  cafe: {
    local: '/emprende/cafe.jpg',
    fallback: 'https://images.unsplash.com/photo-1554118811-1e0d58224f24?w=800&q=80',
    claveAlt: 'emprende.fotoCafeAlt',
  },
  mercado: {
    local: '/emprende/mercado.jpg',
    fallback: 'https://images.unsplash.com/photo-1488459716781-31db52582fe9?w=800&q=80',
    claveAlt: 'emprende.fotoMercadoAlt',
  },
  registro: {
    local: '/emprende/registro.jpg',
    fallback: 'https://images.unsplash.com/photo-1454165804606-c3d57bc86b40?w=800&q=80',
    claveAlt: 'emprende.fotoRegistroAlt',
  },
} as const satisfies Record<string, FotoEmprende>

export const FOTOS_GALERIA: readonly FotoEmprende[] = [
  FOTOS_EMPRENDE.local,
  FOTOS_EMPRENDE.caja,
  FOTOS_EMPRENDE.tienda,
  FOTOS_EMPRENDE.cafe,
]

/**
 * Feria: solo fotos que existen en `public/emprende/`. feria-1/2/3.jpg nunca se subieron (404) y dos de sus respaldos
 * de Unsplash ya no existen (QA 2026-11-30, B5). Cuando el dueño aporte esas fotos, volver a agregarlas acá.
 */
export const FOTOS_FERIA: readonly FotoEmprende[] = [
  FOTOS_EMPRENDE.mercado,
  FOTOS_EMPRENDE.registro,
  FOTOS_EMPRENDE.caja,
  FOTOS_EMPRENDE.local,
]
