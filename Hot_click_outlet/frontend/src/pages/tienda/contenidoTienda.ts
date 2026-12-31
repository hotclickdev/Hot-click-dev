import { useEffect, useState } from 'react'
import { contenidoActivo } from '@/config/featureFlags'
import tiendaService from '@/services/tiendaService'
import { itemsDesdeRespuesta, type ItemContenido } from './contenidoItems'

/**
 * Contenido de la tienda. `null` mientras carga o si no hay (404 por interruptor apagado, error de red,
 * lista vacía): quien lo usa oculta su sección.
 */
export function useContenidoTienda(slug: string | null | undefined): ItemContenido[] | null {
  const [cargado, setCargado] = useState<{ slug: string; items: ItemContenido[] } | null>(null)
  useEffect(() => {
    // Con el interruptor apagado el servidor responde 404 en cada tienda y ficha: ni se pide (N-048).
    if (!slug || !contenidoActivo()) return
    let cancelado = false
    tiendaService.getContenido(slug)
      .then((data) => {
        if (cancelado || data == null) return
        const lista = itemsDesdeRespuesta(data)
        if (lista.length > 0) setCargado({ slug, items: lista })
      })
      .catch(() => undefined)
    return () => { cancelado = true }
  }, [slug])
  return cargado && cargado.slug === slug ? cargado.items : null
}
