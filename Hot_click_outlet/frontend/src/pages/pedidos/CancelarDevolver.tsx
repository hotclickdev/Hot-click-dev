import { useId } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { RUTA_POLITICA_DEVOLUCION, claveMotivo } from '@/legal/politicaDevolucion'
import { urlWhatsApp } from './paquetePedido'
import { estadoDePedido, type PedidoCliente } from './pedidoHelpers'

const BOTON = 'flex w-full items-center justify-center rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-[10px] py-[9px] text-[12px] font-semibold leading-[14px] text-hc-blue-600'

/** Ya cerrados o con el dinero en camino: no hay nada que pedir. */
const SIN_ACCION = new Set(['CANCELADO', 'REEMBOLSO_PENDIENTE', 'REEMBOLSADO'])

type Props = { paquete: PedidoCliente; numero: string }

/**
 * «Cancelar o devolver» del paquete. Quién puede lo decide el servidor (`paquete.devolucion`): acá solo se muestra el
 * motivo cuando ya no se puede. La solicitud la atiende soporte; sin WhatsApp configurado se va a la página de contacto.
 */
export default function CancelarDevolver({ paquete, numero }: Props) {
  const { t } = useTranslation()
  const idMotivo = useId()
  const devolucion = paquete.devolucion
  if (!devolucion || SIN_ACCION.has(estadoDePedido(paquete))) return null
  const wa = urlWhatsApp(t('politicaDevolucion.pedido.mensaje', { numero }))
  return (
    <div className="flex flex-col gap-[6px]">
      {!devolucion.permitida && (
        <button type="button" disabled aria-describedby={idMotivo} className={`${BOTON} cursor-not-allowed opacity-45`}>
          {t('politicaDevolucion.pedido.boton')}
        </button>
      )}
      {devolucion.permitida && wa && (
        <a href={wa} target="_blank" rel="noopener noreferrer" aria-describedby={idMotivo} className={BOTON}>
          {t('politicaDevolucion.pedido.boton')}
        </a>
      )}
      {devolucion.permitida && !wa && (
        <Link to="/contacto" aria-describedby={idMotivo} className={BOTON}>{t('politicaDevolucion.pedido.boton')}</Link>
      )}
      <p className="text-[12px] leading-4 text-hc-n-600">
        <span id={idMotivo}>{t(devolucion.permitida ? 'politicaDevolucion.pedido.ayuda' : claveMotivo(devolucion.motivo))}</span>{' '}
        <Link to={RUTA_POLITICA_DEVOLUCION} className="font-semibold text-hc-blue-600">{t('politicaDevolucion.verPolitica')}</Link>
      </p>
    </div>
  )
}
