import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import PosQrImagen from '@/pages/admin/pos/PosQrImagen'
import { formatPrice } from '@/utils/format'
import { esUrlPago, estadoCobroQr, estadoHttp, repartidorService, type Parada } from './rutasReparto'

const BOTON = 'inline-flex min-h-11 flex-1 items-center justify-center rounded-[12px] px-3 text-sm font-semibold'
const BOTON_PRIMARIO = `${BOTON} bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo`
const BOTON_SECUNDARIO = `${BOTON} border border-hc-n-200 bg-hc-n-0 text-hc-n-900 disabled:opacity-60`

/** Mientras el QR está abierto la ruta se relee cada tanto para ver si ONVO ya confirmó el pago. */
export const INTERVALO_REVISION_MS = 10_000

function horaCorta(valor: string | null | undefined, idioma: string): string | null {
  if (!valor) return null
  const fecha = new Date(valor)
  if (Number.isNaN(fecha.getTime())) return null
  return new Intl.DateTimeFormat(idioma || 'es', { timeStyle: 'short' }).format(fecha)
}

/**
 * M-QR: «Cobrar por QR» de una parada con efectivo pendiente. El servidor crea (o reutiliza) un enlace de pago de
 * ONVO por el monto exacto; el comprador lo escanea y paga directo a ONVO. El pago lo confirma el servidor con ONVO;
 * esta pantalla solo lo muestra.
 */
export default function CobroQrParada({ token, parada, alCambiar }: Readonly<{
  token: string
  parada: Parada
  alCambiar: () => void
}>) {
  const { t, i18n } = useTranslation()
  const [enviando, setEnviando] = useState(false)
  const [error, setError] = useState('')
  const estado = estadoCobroQr(parada)

  useEffect(() => {
    if (estado !== 'abierto') return undefined
    const id = setInterval(alCambiar, INTERVALO_REVISION_MS)
    return () => clearInterval(id)
  }, [estado, alCambiar])

  async function generar() {
    setError('')
    setEnviando(true)
    try {
      await repartidorService.cobroQr(token, parada.pedidoId)
      alCambiar()
    } catch (e) {
      const http = estadoHttp(e)
      if (http === 429) setError(t('repartidorCobroQr.errorFrecuencia'))
      else if (http === 409) setError(t('repartidorCobroQr.errorNoDisponible'))
      else setError(t('repartidorCobroQr.errorCrear'))
    } finally {
      setEnviando(false)
    }
  }

  async function cancelar() {
    setError('')
    setEnviando(true)
    try {
      await repartidorService.cancelarCobroQr(token, parada.pedidoId)
      alCambiar()
    } catch (e) {
      setError(estadoHttp(e) === 409 ? t('repartidorCobroQr.errorCancelar') : t('repartidorCobroQr.errorCrear'))
      alCambiar()
    } finally {
      setEnviando(false)
    }
  }

  if (estado === 'pagado') {
    return (
      <p className="mt-3 rounded-[12px] bg-hc-success-bg px-3 py-2 text-sm font-semibold text-hc-success-text">
        {t('repartidorCobroQr.pagado')}
      </p>
    )
  }

  if (estado === 'disponible') {
    return (
      <div className="mt-3 flex flex-col gap-2">
        <button type="button" className={BOTON_SECUNDARIO} disabled={enviando} onClick={() => void generar()}>
          {enviando ? t('repartidorCobroQr.generando') : t('repartidorCobroQr.boton')}
        </button>
        <p className="text-xs text-hc-n-600">{t('repartidorCobroQr.ayuda')}</p>
        {error && <p role="alert" className="text-sm text-hc-primary-text">{error}</p>}
      </div>
    )
  }

  if (estado !== 'abierto' || !parada.cobroQr || !esUrlPago(parada.cobroQr.url)) return null
  const url = parada.cobroQr.url
  const vence = horaCorta(parada.cobroQr.expiraEn, i18n.language)

  return (
    <section className="mt-3 flex flex-col items-center gap-2 rounded-[14px] border border-hc-n-200 bg-hc-n-50 p-3 text-center text-hc-n-900">
      <h3 className="text-sm font-semibold">{t('repartidorCobroQr.titulo')}</h3>
      {parada.cobroQr.monto != null && (
        <p className="font-display text-[24px] font-extrabold">{formatPrice(parada.cobroQr.monto)}</p>
      )}
      <div className="rounded-[12px] bg-white p-2">
        <PosQrImagen value={url} size={220} alt={t('repartidorCobroQr.altQr')} />
      </div>
      <a className="text-sm font-semibold text-hc-blue-600 underline" href={url} target="_blank" rel="noopener noreferrer">
        {t('repartidorCobroQr.abrirEnlace')}
      </a>
      <p className="text-xs text-hc-n-600">{t('repartidorCobroQr.esperando')}</p>
      {vence && <p className="text-xs text-hc-n-600">{t('repartidorCobroQr.vence', { hora: vence })}</p>}
      {error && <p role="alert" className="text-sm text-hc-primary-text">{error}</p>}
      <div className="flex w-full gap-2">
        <button type="button" className={BOTON_PRIMARIO} disabled={enviando} onClick={alCambiar}>
          {t('repartidorCobroQr.actualizar')}
        </button>
        <button type="button" className={BOTON_SECUNDARIO} disabled={enviando} onClick={() => void cancelar()}>
          {t('repartidorCobroQr.cancelar')}
        </button>
      </div>
      <p className="text-xs text-hc-n-600">{t('repartidorCobroQr.cancelarAyuda')}</p>
    </section>
  )
}
