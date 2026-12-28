import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import useWishlistStore from '@/store/wishlistStore'
import { productService, normalizeProduct } from '@/services/productService'
import { useToast } from '@/components/ui/Toast'
import { formatPrice } from '@/utils/format'
import type { ItemWishlist } from '@/types/carrito'
import type { Id } from '@/types/api'
import type { ProductoBackend } from '@/types/producto'
import { partirEnTandas, debeAnotarRevision, productosRespondidos } from './wishlistAlertTandas'
import type { ResultadoPeticion } from './wishlistAlertTandas'

const findById = (list: ItemWishlist[], id: Id | undefined) => list.find((i) => i.id === id)

const LOW_STOCK = 3
const CHECK_KEY = 'hc-wishlist-alert-ts'
const INTERVAL_MS = 4 * 60 * 60 * 1000  // re-check every 4 h
const BLOCKED_PATHS = ['/checkout', '/pago/', '/pos/', '/carrito', '/login', '/registro']

const leerUltimaRevision = (): number => {
  try { return Number(localStorage.getItem(CHECK_KEY) ?? 0) } catch { return 0 }
}

const anotarRevision = (): void => {
  try { localStorage.setItem(CHECK_KEY, String(Date.now())) } catch { /* modo privado */ }
}

const pedirUno = async (item: ItemWishlist): Promise<ResultadoPeticion> => {
  try {
    const r = await productService.getById(item.id)
    const crudo: unknown = r.data ?? r
    return { id: item.id, respondido: true, producto: normalizeProduct(crudo as ProductoBackend) ?? undefined }
  } catch (err: unknown) {
    // Un 404 cuenta como respuesta: el producto ya no existe. Sin `response` no hubo conexión.
    const conRespuesta = typeof err === 'object' && err !== null
      && Boolean((err as { response?: unknown }).response)
    return { id: item.id, respondido: conRespuesta }
  }
}

export function useWishlistAlert() {
  const items = useWishlistStore((s) => s.items)
  const updatePrice = useWishlistStore((s) => s.updatePrice)
  const toast = useToast()
  const { pathname } = useLocation()

  useEffect(() => {
    if (BLOCKED_PATHS.some((p) => pathname.startsWith(p))) return
    if (!items.length) return
    if (Date.now() - leerUltimaRevision() < INTERVAL_MS) return

    let cancelado = false
    const guardadosAhora = () => useWishlistStore.getState().items

    const revisar = async (): Promise<void> => {
      let resultados: ResultadoPeticion[] = []
      for (const tanda of partirEnTandas(items)) {
        if (cancelado) return
        resultados = resultados.concat(await Promise.all(tanda.map(pedirUno)))
      }
      if (cancelado) return
      if (!debeAnotarRevision(resultados)) return
      anotarRevision()

      const fresh = productosRespondidos(resultados)

      // ── Stock bajo ──
      const lowStock = fresh.filter((p) => p.stock > 0 && p.stock <= LOW_STOCK)
      if (lowStock.length === 1) {
        toast({
          message: `¡Solo quedan ${lowStock[0].stock} unidades de "${lowStock[0].nombre}"!`,
          type: 'warning',
          duration: 7000,
        })
      } else if (lowStock.length > 1) {
        toast({
          message: `${lowStock.length} productos de tu wishlist tienen stock bajo.`,
          type: 'warning',
          duration: 7000,
        })
      }

      // ── Bajada de precio ──
      const savedNow = guardadosAhora()
      for (const current of fresh) {
        if (cancelado) return
        const saved = findById(savedNow, current.id)
        if (!saved || !current.precio) continue
        const drop = saved.precio - current.precio
        if (drop >= 1000) {
          toast({
            message: `¡Bajó el precio! "${current.nombre}" pasó de ${formatPrice(saved.precio)} a ${formatPrice(current.precio)}`,
            type: 'success',
            duration: 9000,
          })
          updatePrice(current.id as Id, current.precio)
        }
      }
    }

    void revisar()
    return () => { cancelado = true }
  }, []) // run once on mount — interval guards re-checking
}
