import { useState, useEffect, useMemo } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Spinner from '@/components/ui/Spinner'
import PantallaSinConexion from '@/components/comprador/estados/PantallaSinConexion'
import useAuthStore from '@/store/authStore'
import ListaPedidosComprador from './pedidos/ListaPedidosComprador'
import DetallePedidoComprador from './pedidos/DetallePedidoComprador'
import PedidosEmptyState from './pedidos/PedidosEmptyState'
import {
  pedidoPorNumero, pedidosDelComprador, type FiltroPedidos,
} from './pedidos/pedidoVistaHelpers'
import { cargarHistorialComprador } from './pedidos/historialComprador'
import { vistaMisPedidos } from './pedidos/vistaMisPedidos'
import type { PedidoCliente } from './pedidos/pedidoHelpers'
import { etiquetaPedido } from './perfil/cuenta/cuentaHelpers'
import CuentaShell from './perfil/cuenta/CuentaShell'

/** Mis pedidos (`28:1310`) y detalle por paquete (`29:1434`, con `?pedido=<numero>`). */
export default function MisPedidosPage() {
  const navigate = useNavigate()
  const { t } = useTranslation()
  const [busqueda] = useSearchParams()
  const userId = useAuthStore((s) => s.userId)
  const token = useAuthStore((s) => s.token)
  const [orders, setOrders] = useState<PedidoCliente[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<unknown>(null)
  const [intento, setIntento] = useState(0)
  const [filtro, setFiltro] = useState<FiltroPedidos>('todos')

  useEffect(() => {
    if (!token) { navigate('/login'); return }
    if (!userId) return
    let cancelado = false
    cargarHistorialComprador(userId)
      .then((todos) => { if (!cancelado) { setOrders(todos); setError(null) } })
      .catch((e: unknown) => { if (!cancelado) setError(e ?? new Error('historial')) })
      .finally(() => { if (!cancelado) setLoading(false) })
    return () => { cancelado = true }
  }, [userId, token, navigate, intento])

  const reintentar = () => { setLoading(true); setError(null); setIntento((n) => n + 1) }
  const pedidos = useMemo(() => pedidosDelComprador(orders), [orders])
  const numeroDetalle = busqueda.get('pedido')
  const detalle = pedidoPorNumero(pedidos, numeroDetalle)
  const vista = vistaMisPedidos({ cargando: loading, error, cantidad: pedidos.length, numeroDetalle, hayDetalle: detalle != null })

  if (vista === 'sinConexion') return <PantallaSinConexion onReintentar={reintentar} />

  const cuerpo = (() => {
    switch (vista) {
      case 'cargando':
        return <div className="flex justify-center py-16"><Spinner variante="figma" /></div>
      case 'error':
        return (
          <div role="alert" className="flex flex-col items-center gap-3 px-4 py-10 text-center">
            <p className="text-[13px] text-hc-n-600">{t('common.error')}</p>
            <button type="button" onClick={reintentar} className="rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-[10px] text-[14px] font-semibold text-hc-n-900">
              {t('estadosComprador.reintentar')}
            </button>
          </div>
        )
      case 'detalle':
        return detalle && <DetallePedidoComprador pedido={detalle} />
      case 'noEncontrado':
        return <p className="px-4 py-10 text-center text-[13px] text-hc-n-600">{t('pedidoDetalle.noEncontrado')}</p>
      case 'vacio':
        return <PedidosEmptyState onVerProductos={() => navigate('/categorias')} />
      default:
        return <ListaPedidosComprador pedidos={pedidos} filtro={filtro} onFiltro={setFiltro} />
    }
  })()

  const titulo = numeroDetalle && detalle
    ? t('pedidoDetalle.titulo', { numero: etiquetaPedido(detalle.numero) })
    : t('cuenta.menu.pedidos')

  return (
    <CuentaShell
      seccion="pedidos"
      titulo={titulo}
      movil={{ atras: numeroDetalle ? '/mis-pedidos' : '/perfil', barraInferior: !numeroDetalle }}
    >
      {cuerpo}
    </CuentaShell>
  )
}
