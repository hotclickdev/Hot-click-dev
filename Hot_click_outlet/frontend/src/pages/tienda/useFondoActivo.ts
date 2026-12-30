import { useState } from 'react'
import { temasTiendaActivo } from '@/config/featureFlags'
import { srcFondo, type AparienciaTienda } from '@/services/aparienciaTienda'

/**
 * Imagen de fondo de la tienda pública (`VITE_FF_TEMAS_TIENDA` + `apariencia.fondoUrl`). Sin fondo, o con el interruptor
 * apagado, la tienda se ve como siempre. Un fondo que falla al cargar se descarta y queda la tienda de siempre.
 */
export function useFondoActivo(apariencia: AparienciaTienda | null): { src: string | null; alFallar: () => void } {
  const [fallida, setFallida] = useState<string | null>(null)
  const src = temasTiendaActivo() && apariencia ? srcFondo(apariencia.fondoUrl, 1200) : null
  return { src: src !== null && src !== fallida ? src : null, alFallar: () => setFallida(src) }
}
