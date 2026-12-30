import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_PEDIDOS } from '../iconosPedidos'
import { accionesHabilitadas, urlWhatsApp } from '../paquetePedido'
import { mensajeWhatsApp } from '../textosPedido'
import type { CompraCliente } from '../comprasCliente'
import { rutaOpinar } from '../../perfil/cuenta/cuentaHelpers'
import type { PedidoCliente } from '../pedidoHelpers'

const RUTA_GARANTIA = '/servicios'

const BOTON = 'flex min-h-11 min-w-24 flex-1 items-center justify-center gap-[6px] rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-[10px] py-[6px] text-[12px] font-semibold leading-[14px] text-hc-blue-600'

function Contenido({ icono, texto }: { icono: string; texto: string }): ReactNode {
  return (
    <>
      <IconoFigma src={icono} size={15} />
      <span>{texto}</span>
    </>
  )
}

function AccionAlEntregar({ habilitada, to, icono, texto }: { habilitada: boolean; to: string; icono: string; texto: string }) {
  if (!habilitada) {
    return <button type="button" disabled className={`${BOTON} cursor-default opacity-45`}><Contenido icono={icono} texto={texto} /></button>
  }
  return <Link to={to} className={BOTON}><Contenido icono={icono} texto={texto} /></Link>
}

/** WhatsApp, Garantía y Opinar del paquete (Figma `37:1405`). */
export default function AccionesPaquete({ compra, paquete }: { compra: CompraCliente; paquete: PedidoCliente }) {
  const { t } = useTranslation()
  const entregado = accionesHabilitadas(paquete)
  const wa = urlWhatsApp(mensajeWhatsApp(t, compra, paquete))
  return (
    <div className="flex flex-wrap items-center gap-[8px]">
      {wa && (
        <a href={wa} target="_blank" rel="noopener noreferrer" className={BOTON}>
          <Contenido icono={ICONOS_PEDIDOS.whatsapp} texto={t('misPedidos.paquete.whatsapp')} />
        </a>
      )}
      <AccionAlEntregar habilitada={entregado} to={RUTA_GARANTIA} icono={ICONOS_PEDIDOS.garantia} texto={t('misPedidos.paquete.garantia')} />
      <AccionAlEntregar habilitada={entregado} to={rutaOpinar({ pedidoId: paquete.id })} icono={ICONOS_PEDIDOS.opinar} texto={t('misPedidos.paquete.opinar')} />
    </div>
  )
}
