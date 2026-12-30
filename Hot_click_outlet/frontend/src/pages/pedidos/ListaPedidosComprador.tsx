import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { formatPrice } from '@/utils/format'
import { fechaConAnio, miniaturasDePedido, textoProductosPedido } from '../perfil/cuenta/cuentaHelpers'
import { IcoChevron } from '../perfil/cuenta/iconosCuenta'
import { Miniatura } from '../perfil/cuenta/piezasCuenta'
import ChipEstadoPedido from './ChipEstadoPedido'
import { pieTarjetaPedido } from './pieTarjetaPedido'
import {
  FILTROS_PEDIDOS, cantidadProductos, filtrarPedidos, tiendasDelPedido,
  type FiltroPedidos, type PedidoComprador,
} from './pedidoVistaHelpers'

type ListaPedidosCompradorProps = {
  pedidos: PedidoComprador[]
  filtro: FiltroPedidos
  onFiltro: (filtro: FiltroPedidos) => void
}

function TarjetaPedido({ pedido }: { pedido: PedidoComprador }) {
  const { t, i18n } = useTranslation()
  const pie = pieTarjetaPedido(t, pedido, i18n.language)
  const fotos = miniaturasDePedido(pedido.paquetes, 2)
  const nombres = textoProductosPedido(t, pedido.paquetes)
  const productos = cantidadProductos(pedido)
  const tiendas = tiendasDelPedido(pedido)
  const etiqueta = /^\d+$/.test(pedido.numero) ? `#${pedido.numero}` : pedido.numero
  const detalle = productos > 0
    ? [t('misPedidos.productos', { count: productos }), tiendas > 1 ? t('misPedidos.tiendas', { count: tiendas }) : null].filter(Boolean).join(' · ')
    : ''
  return (
    <article className="flex flex-col gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px] leading-[normal]">
      <div className="flex items-center justify-between gap-2">
        <div className="flex min-w-0 flex-col gap-px">
          <h2 className="truncate text-[14px] font-semibold leading-4 text-hc-n-900">{t('misPedidos.pedido', { numero: etiqueta })}</h2>
          <p className="text-[12px] leading-[14px] text-hc-n-600">{fechaConAnio(pedido.fecha, i18n.language)}</p>
        </div>
        <ChipEstadoPedido estado={pedido.estado} />
      </div>
      <div className="flex items-center gap-2">
        {fotos.map((f, i) => <Miniatura key={i} src={f.src} tam={52} />)}
        {/* Nombre del producto: sin foto, el número solo no distingue un pedido de otro (QA C-009). */}
        <p className="min-w-0 flex-1 truncate text-[13px] font-medium text-hc-n-900">{nombres}</p>
        <div className="flex shrink-0 flex-col items-end gap-px">
          <p className="font-display text-[15px] font-bold text-hc-n-900">{formatPrice(pedido.total)}</p>
          {detalle && <p className="text-[12px] text-hc-n-600">{detalle}</p>}
        </div>
      </div>
      <div className="flex items-center justify-between gap-2">
        <p className="min-w-0 text-[12px] text-hc-n-600">{pie}</p>
        <Link
          to={`/mis-pedidos?pedido=${encodeURIComponent(pedido.numero)}`}
          aria-label={t('misPedidos.verDetalleDe', { numero: etiqueta })}
          className="flex shrink-0 items-center gap-[2px] text-[13px] font-semibold text-hc-blue-600"
        >
          {t('misPedidos.verDetalle')}
          <IcoChevron size={14} />
        </Link>
      </div>
    </article>
  )
}

/** Mis pedidos: Figma `28:1310`. Chips de filtro (con desplazamiento horizontal) y una tarjeta por pedido. */
export default function ListaPedidosComprador({ pedidos, filtro, onFiltro }: ListaPedidosCompradorProps) {
  const { t } = useTranslation()
  const visibles = filtrarPedidos(pedidos, filtro)
  return (
    <div className="flex flex-col lg:mx-auto lg:w-full lg:max-w-[560px]">
      {/* En escritorio no hay barra interna: el título de la pantalla es este h1 (Figma no dibuja la versión de escritorio). */}
      <h1 className="hidden font-display text-[28px] font-bold leading-[normal] text-hc-n-900 lg:block lg:pt-8">{t('cuenta.menu.pedidos')}</h1>
      <div role="tablist" aria-label={t('misPedidos.filtros.etiqueta')} className="flex gap-2 overflow-x-auto pt-[7px] pl-4 [scrollbar-width:none] lg:pl-0">
        {FILTROS_PEDIDOS.map((id) => {
          const activo = id === filtro
          return (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={activo}
              onClick={() => onFiltro(id)}
              className="group flex min-h-11 shrink-0 items-center text-[13px] font-medium leading-[normal] focus-visible:outline-none"
            >
              <span className={`rounded-full border px-[14px] py-2 group-focus-visible:outline-2 group-focus-visible:outline-offset-2 group-focus-visible:outline-hc-focus-ring ${activo ? 'border-hc-blue-600 bg-hc-blue-600 text-hc-n-0' : 'border-hc-n-200 bg-hc-n-0 text-hc-n-900'}`}>
                {t(`misPedidos.filtros.${id}`)}
              </span>
            </button>
          )
        })}
      </div>
      <div className="flex flex-col gap-3 px-4 pb-5 pt-3 lg:px-0">
        {visibles.length === 0
          ? <p className="py-8 text-center text-[13px] text-hc-n-600">{t('misPedidos.sinResultados')}</p>
          : visibles.map((p) => <TarjetaPedido key={p.clave} pedido={p} />)}
      </div>
    </div>
  )
}
