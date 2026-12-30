import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { productService } from '@/services/productService'
import useCartStore from '@/store/cartStore'
import { avisarSiTopeCarrito } from '@/store/avisarTopeCarrito'
import { useToast } from '@/components/ui/Toast'
import type { Producto } from '@/types/producto'
import { lineasDeRecompra, planearRecompra } from './recompra'
import type { PedidoComprador } from './pedidoVistaHelpers'

/**
 * «Volver a comprar» (VITE_FF_COMPRA_RAPIDA): consulta cada producto del pedido, mete al carrito lo que sigue disponible
 * (con el precio y el stock de hoy) y lleva a revisar el pedido; lo que no se pudo se nombra en un aviso.
 */
export function useVolverAComprar(pedido: PedidoComprador) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const toast = useToast()
  const [cargando, setCargando] = useState(false)

  async function volverAComprar() {
    if (cargando) return
    const lineas = lineasDeRecompra(pedido)
    if (lineas.length === 0) return
    setCargando(true)
    try {
      const respuestas = await Promise.allSettled(lineas.map((l) => productService.getById(l.id)))
      if (respuestas.every((r) => r.status === 'rejected')) {
        toast({ message: t('pedidoDetalle.recompraError'), type: 'error' })
        return
      }
      const vigentes = new Map<number, Producto | null>()
      respuestas.forEach((r, i) => vigentes.set(lineas[i].id, r.status === 'fulfilled' ? (r.value.data as Producto | null) : null))
      const plan = planearRecompra(lineas, vigentes)
      const { addItem } = useCartStore.getState()
      let agregados = 0
      for (const { producto, cantidad } of plan.agregar) {
        if (avisarSiTopeCarrito(addItem(producto, cantidad), (m) => toast({ message: m, type: 'error' }))) agregados += 1
      }
      if (plan.omitidos.length > 0) {
        toast({ message: t('pedidoDetalle.recompraOmitidos', { lista: plan.omitidos.join(', ') }), type: 'warning' })
      }
      if (agregados === 0) {
        if (plan.omitidos.length === 0) toast({ message: t('pedidoDetalle.recompraNada'), type: 'warning' })
        return
      }
      toast({ message: t('pedidoDetalle.recompraOk', { cantidad: agregados }), type: 'success' })
      navigate('/carrito')
    } finally {
      setCargando(false)
    }
  }

  return { volverAComprar, cargando }
}
