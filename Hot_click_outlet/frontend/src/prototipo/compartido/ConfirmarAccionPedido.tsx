import { useTranslation } from 'react-i18next'
import { formatoColon } from '@/theme/formatoColon'

const TEXTOS = {
  pago: { pregunta: 'despacho.confirmar.pago', si: 'despacho.confirmar.pagoSi' },
  cancelar: { pregunta: 'despacho.confirmar.cancelar', si: 'despacho.confirmar.cancelarSi' },
  cobro: { pregunta: 'despacho.confirmar.cobro', si: 'despacho.confirmar.cobroSi' },
  entrega: { pregunta: 'entregaNegocio.pregunta', si: 'entregaNegocio.confirmar' },
} as const

export type AccionPedido = keyof typeof TEXTOS

type Props = Readonly<{
  accion: AccionPedido
  monto: number
  ocupado: boolean
  onConfirmar: () => void
  onVolver: () => void
}>

const BASE = 'flex min-h-11 w-full items-center justify-center rounded-[14px] px-4 py-3 text-sm font-bold disabled:pointer-events-none'

/**
 * US-04: cancelar, confirmar un pago o registrar un cobro no se hacen con un toque. Ocupa el lugar de los botones
 * de la vista y pregunta con el monto y la consecuencia. «No, volver» va primero: un doble toque no cae sobre el «Sí».
 */
export default function ConfirmarAccionPedido({ accion, monto, ocupado, onConfirmar, onVolver }: Props) {
  const { t } = useTranslation()
  const pregunta = t(TEXTOS[accion].pregunta, { monto: formatoColon(monto) })
  return (
    <div className="flex flex-col gap-2" role="group" aria-label={pregunta}>
      <p className="text-[15px] font-semibold text-hc-text">{pregunta}</p>
      <button
        type="button"
        autoFocus
        disabled={ocupado}
        onClick={onVolver}
        className={`${BASE} border border-hc-border bg-hc-surface text-hc-text disabled:opacity-40`}
      >
        {t('despacho.confirmar.volver')}
      </button>
      <button
        type="button"
        disabled={ocupado}
        onClick={onConfirmar}
        className={`${BASE} bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo`}
      >
        {ocupado ? t('despacho.guardando') : t(TEXTOS[accion].si)}
      </button>
    </div>
  )
}
