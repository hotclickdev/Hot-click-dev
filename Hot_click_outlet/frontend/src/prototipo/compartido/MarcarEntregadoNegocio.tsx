import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeErrorDespacho } from './estadoPedidoVendedor'
import { marcarEntregadoNegocioApi } from './pedidosVendedorApi'

type Props = Readonly<{
  pedidoId: string
  /** Se llama cuando el backend confirma la entrega (la pantalla vuelve al listado o recarga). */
  onListo: () => void
}>

/**
 * R-002: «Marcar como entregado» con confirmación, para retiro en tienda y entrega propia del negocio. Quien la usa
 * decide cuándo mostrarla con `puedeMarcarEntregado`; el backend vuelve a exigir método de envío, estado y rol.
 */
export default function MarcarEntregadoNegocio({ pedidoId, onListo }: Props) {
  const { t } = useTranslation()
  const [confirmando, setConfirmando] = useState(false)
  const [guardando, setGuardando] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function marcar() {
    setGuardando(true)
    setError(null)
    try {
      await marcarEntregadoNegocioApi(pedidoId)
      onListo()
    } catch (err: unknown) {
      console.error('[MarcarEntregadoNegocio]', err)
      setError(mensajeErrorDespacho(err, t('entregaNegocio.error')))
    } finally {
      setGuardando(false)
    }
  }

  const base = 'flex min-h-11 w-full items-center justify-center rounded-[14px] px-4 py-3 text-sm font-bold disabled:pointer-events-none'
  if (!confirmando) {
    return (
      <button
        type="button"
        onClick={() => setConfirmando(true)}
        className={`${base} border border-hc-border bg-hc-surface text-hc-text`}
      >
        {t('entregaNegocio.marcar')}
      </button>
    )
  }
  return (
    <div className="flex flex-col gap-2" role="group" aria-label={t('entregaNegocio.marcar')}>
      <p className="text-[15px] font-semibold text-hc-text">{t('entregaNegocio.pregunta')}</p>
      {error ? <p role="alert" className="text-sm text-hc-danger">{error}</p> : null}
      <button
        type="button"
        disabled={guardando}
        onClick={() => void marcar()}
        className={`${base} bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo`}
      >
        {guardando ? t('entregaNegocio.guardando') : t('entregaNegocio.confirmar')}
      </button>
      <button
        type="button"
        disabled={guardando}
        onClick={() => {
          setError(null)
          setConfirmando(false)
        }}
        className={`${base} border border-hc-border bg-hc-surface text-hc-text disabled:opacity-40`}
      >
        {t('entregaNegocio.cancelar')}
      </button>
    </div>
  )
}
