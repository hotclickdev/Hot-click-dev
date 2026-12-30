import { useCallback, useEffect, useState } from 'react'
import { aPedidoEmprendedor, aPedidoSeller, cargarPedidosVendedor } from '@/prototipo/compartido/pedidosVendedorApi'
import type { PedidoEmprendedor } from '../types'

/**
 * Pedidos reales del vendedor (`orderService`).
 */
export function usePedidosEmprendedor() {
  const [pedidos, setPedidos] = useState<PedidoEmprendedor[]>([])
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const cargar = useCallback((esVigente: () => boolean) => {
    cargarPedidosVendedor()
      .then((lista) => {
        if (!esVigente()) return
        setPedidos(lista.map(aPedidoEmprendedor))
        setError(null)
      })
      .catch((err: unknown) => {
        console.error('[pedidosVendedor]', err)
        if (!esVigente()) return
        setPedidos([])
        setError('No se pudieron cargar los pedidos.')
      })
      .finally(() => {
        if (esVigente()) setCargando(false)
      })
  }, [])

  useEffect(() => {
    let vivo = true
    cargar(() => vivo)
    return () => { vivo = false }
  }, [cargar])

  /** Vuelve a pedir los pedidos sin mostrar la pantalla de carga (tras un cambio de estado). */
  const recargar = useCallback(() => cargar(() => true), [cargar])

  return { pedidos, seller: pedidos.map(aPedidoSeller), cargando, error, recargar }
}
