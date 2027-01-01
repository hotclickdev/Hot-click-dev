import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ConfirmModal } from '@/components/ui/ConfirmModal'
import { authService } from '@/services/authService'
import { sesionesDe, fechaSesion, type SesionAbierta } from './sesionesHelpers'

type Estado = 'cargando' | 'lista' | 'error' | 'oculto'

/**
 * «Sesiones abiertas»: cada equipo con la cuenta abierta, con opción de cerrarlo (menos este).
 * Si el servidor responde 403 (comprador de una cuenta elevada o soporte) la sección no se muestra.
 */
export default function SesionesAbiertas() {
  const { t, i18n } = useTranslation()
  const [sesiones, setSesiones] = useState<SesionAbierta[]>([])
  const [estado, setEstado] = useState<Estado>('cargando')
  const [marca, setMarca] = useState(0)
  const [porCerrar, setPorCerrar] = useState<SesionAbierta | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState(false)

  useEffect(() => {
    let activo = true
    authService.listarSesiones()
      .then(({ data }) => {
        if (!activo) return
        setSesiones(sesionesDe(data))
        setEstado('lista')
      })
      .catch((e: { response?: { status?: number } }) => {
        if (activo) setEstado(e.response?.status === 403 ? 'oculto' : 'error')
      })
    return () => { activo = false }
  }, [marca])

  const cerrar = async () => {
    if (!porCerrar) return
    setEnviando(true)
    setFallo(false)
    try {
      await authService.cerrarSesionDeEquipo(porCerrar.id)
    } catch {
      setFallo(true)
    } finally {
      setEnviando(false)
      setPorCerrar(null)
      setMarca((n) => n + 1)
    }
  }

  if (estado === 'oculto') return null

  return (
    <>
      <p className="text-[11px] font-semibold uppercase leading-[normal] text-hc-n-600">{t('sesionesAbiertas.titulo')}</p>
      <div className="flex flex-col divide-y divide-hc-n-200 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-[14px] py-[2px]">
        {estado === 'cargando' && <p className="py-3 text-[12px] text-hc-n-600">{t('sesionesAbiertas.cargando')}</p>}
        {estado === 'error' && (
          <div className="flex items-center justify-between gap-3 py-3">
            <p role="alert" className="text-[12px] text-hc-n-600">{t('sesionesAbiertas.errorCargar')}</p>
            <button type="button" className="text-[14px] font-semibold text-hc-blue-600" onClick={() => { setEstado('cargando'); setMarca((n) => n + 1) }}>
              {t('sesionesAbiertas.reintentar')}
            </button>
          </div>
        )}
        {estado === 'lista' && sesiones.length === 0 && <p className="py-3 text-[12px] text-hc-n-600">{t('sesionesAbiertas.vacio')}</p>}
        {estado === 'lista' && sesiones.map((sesion) => (
          <div key={sesion.id} className="flex items-center gap-3 py-3 leading-[normal]">
            <span className="flex min-w-0 flex-1 flex-col gap-px">
              <span className="truncate text-[14px] font-medium text-hc-n-900">{sesion.dispositivo ?? t('sesionesAbiertas.sinNombre')}</span>
              <span className="text-[12px] text-hc-n-600">{t('sesionesAbiertas.ultimaVez', { fecha: fechaSesion(sesion.ultimaActividad, i18n.language) })}</span>
            </span>
            {sesion.actual
              ? <span className="text-[12px] font-semibold text-hc-n-600">{t('sesionesAbiertas.esteEquipo')}</span>
              : (
                <button type="button" className="text-[14px] font-semibold text-hc-red-600" onClick={() => setPorCerrar(sesion)}>
                  {t('sesionesAbiertas.cerrar')}
                </button>
              )}
          </div>
        ))}
      </div>
      {fallo && <p role="alert" className="text-[12px] text-hc-red-600">{t('sesionesAbiertas.errorCerrar')}</p>}
      <ConfirmModal
        open={porCerrar !== null}
        onClose={() => { if (!enviando) setPorCerrar(null) }}
        onConfirm={() => { void cerrar() }}
        title={t('sesionesAbiertas.tituloDialogo')}
        message={t('sesionesAbiertas.mensajeDialogo')}
        confirmLabel={t('sesionesAbiertas.confirmar')}
        cancelLabel={t('sesionesAbiertas.cancelar')}
        loading={enviando}
      />
    </>
  )
}
