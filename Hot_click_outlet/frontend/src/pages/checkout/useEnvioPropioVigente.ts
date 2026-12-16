import { useEffect, useMemo, useState } from 'react'
import { productService } from '@/services/productService'
import type { PaqueteCheckout } from './checkoutHelpers'

export type EnvioPropioVigente = { activo: boolean; tarifa: number }

/**
 * El carrito guarda la bodega como estaba al agregar el producto: la tarifa del envío propio (o que esté activo)
 * puede haber cambiado. Reemplaza lo del carrito por lo que dice el servidor ahora (misma regla con la que cobra).
 * Sin respuesta de la fuente, se deja lo del carrito: el servidor igual recalcula y rechaza lo que ya no aplica.
 */
export function aplicarEnvioPropioVigente(
  paquetes: PaqueteCheckout[],
  vigentes: Record<string, EnvioPropioVigente>,
): PaqueteCheckout[] {
  return paquetes.map((p) => {
    const v = vigentes[p.bodegaId]
    if (!v) return p
    return { ...p, envioPropio: v.activo ? { tarifa: Math.max(0, v.tarifa) } : null }
  })
}

/** Al abrir el checkout, revalida con el servidor la bodega de cada paquete (un producto por paquete). */
export function useEnvioPropioVigente(paquetes: PaqueteCheckout[]): PaqueteCheckout[] {
  const [vigentes, setVigentes] = useState<Record<string, EnvioPropioVigente>>({})
  const clave = paquetes.map((p) => `${p.bodegaId}:${String(p.items[0]?.id ?? '')}`).join('|')

  useEffect(() => {
    let vivo = true
    for (const p of paquetes) {
      const id = p.items[0]?.id
      if (id == null || p.bodegaId === 'sin-bodega') continue
      void productService.getById(id).then((r) => {
        const prod = r.data
        if (!vivo || !prod) return
        const vigente = { activo: Boolean(prod.bodegaEnvioPropio), tarifa: Number(prod.bodegaEnvioPropioTarifa) || 0 }
        setVigentes((prev) => ({ ...prev, [p.bodegaId]: vigente }))
      }).catch(() => undefined)
    }
    return () => { vivo = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [clave])

  return useMemo(() => aplicarEnvioPropioVigente(paquetes, vigentes), [paquetes, vigentes])
}
