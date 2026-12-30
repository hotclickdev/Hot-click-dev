import PedidosListaVista from '@/prototipo/compartido/PedidosListaVista'
import MarcoVentas from '@/prototipo/compartido/MarcoVentas'
import GarantiasNegocio from '@/prototipo/compartido/GarantiasNegocio'
import { RUTA_EMPRENDEDOR } from '../constants'
import { usePedidosEmprendedor } from '../hooks/usePedidosEmprendedor'

/**
 * Ventas / pedidos — misma cabecera que Encargos.
 */
export default function PedidosPage() {
  const { seller, cargando, error, recargar } = usePedidosEmprendedor()

  return (
    <PedidosListaVista
      pedidos={seller}
      cargando={cargando}
      error={error}
      hrefPedido={(id) => `${RUTA_EMPRENDEDOR}/pedidos/${id}`}
      onRecargar={recargar}
      hrefHotclick={(id) => `${RUTA_EMPRENDEDOR}/recoleccion?pedido=${encodeURIComponent(id)}`}
      variante="emp"
      mostrarSucursal="nunca"
      encabezado={(
        <>
          <MarcoVentas lado="pedidos" />
          <GarantiasNegocio hrefPedido={(id) => `${RUTA_EMPRENDEDOR}/pedidos/${id}`} />
        </>
      )}
    />
  )
}
