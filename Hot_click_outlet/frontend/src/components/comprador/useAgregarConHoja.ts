import { useNavigate } from 'react-router-dom'
import useCartStore from '@/store/cartStore'
import { avisarSiTopeCarrito } from '@/store/avisarTopeCarrito'
import { useToast } from '@/components/ui/Toast'
import useHojaAgregadoStore from '@/store/hojaAgregadoStore'
import { tienePaqueteDe } from '@/pages/checkout/paquetesCompra'
import { esProductoCotizable } from '@/utils/precioProducto'
import type { Producto } from '@/types/producto'

/**
 * Agrega al carrito y abre la hoja «Agregado a tu pedido» con el paquete al que entró.
 * Un producto «A cotizar» (COTIZACION o RANGO) no se agrega nunca, ni a ₡1: lleva a su ficha para «Solicitar encargo».
 */
export function useAgregarConHoja() {
  const navigate = useNavigate()
  const addItem = useCartStore((s) => s.addItem)
  const mostrar = useHojaAgregadoStore((s) => s.mostrar)
  const toast = useToast()

  return (producto: Producto, cantidad = 1) => {
    if (esProductoCotizable(producto)) {
      navigate(`/productos/${producto.id}`, { state: { product: producto } })
      return
    }
    const mismoPaquete = tienePaqueteDe(useCartStore.getState().items, producto)
    if (!avisarSiTopeCarrito(addItem(producto, cantidad), (m) => toast({ message: m, type: 'error' }))) return
    mostrar({ producto, cantidad, mismoPaquete })
  }
}
