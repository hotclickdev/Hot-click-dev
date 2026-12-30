import { useTranslation } from 'react-i18next'
import { usePedidosEmprendedor } from '@/prototipo/emprendedor/hooks/usePedidosEmprendedor'
import RecoleccionFormulario from './RecoleccionFormulario'
import { inicialDePedido } from './recoleccionHelpers'
import type { RecoleccionCreatePayload } from './recoleccionTipos'

type Props = Readonly<{
  idPedido: string
  enviando: boolean
  onEnviar: (payload: RecoleccionCreatePayload) => Promise<void>
}>

/**
 * Formulario de «HotClick lo lleva» abierto desde un pedido: espera a tener el pedido para llenar cliente, teléfono
 * y dirección. Si el pedido no se encuentra, queda el formulario normal (en blanco).
 */
export default function FormularioDePedido({ idPedido, enviando, onEnviar }: Props) {
  const { t } = useTranslation()
  const { pedidos, cargando } = usePedidosEmprendedor()
  if (cargando) return <p role="status" className="text-sm text-hc-muted">{t('entregas.hotclick.cargandoPedido')}</p>
  const pedido = pedidos.find((p) => p.id === idPedido)
  return (
    <>
      {pedido ? (
        <p role="note" className="mb-3 rounded-xl border border-hc-border bg-hc-surface-2 px-3 py-3 text-sm text-hc-text">
          {t('entregas.hotclick.desdePedido', { id: pedido.id, cliente: pedido.cliente })}
        </p>
      ) : null}
      <RecoleccionFormulario
        key={pedido?.id ?? 'sin-pedido'}
        enviando={enviando}
        onEnviar={onEnviar}
        inicial={pedido ? inicialDePedido(pedido) : undefined}
      />
    </>
  )
}
