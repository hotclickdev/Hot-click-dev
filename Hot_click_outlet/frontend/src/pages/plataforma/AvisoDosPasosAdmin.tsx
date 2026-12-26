import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { authService } from '@/services/authService'
import { fechaLimite, leerAvisoDosPasos, type AvisoDosPasos } from '@/utils/adminDosPasos'

/** Tarjeta del aviso, en el flujo de la página (no flotante). Mismos tokens de aviso que `piezas.tsx`. */
export function TarjetaAvisoDosPasos({ aviso }: { aviso: AvisoDosPasos }) {
  const { t, i18n } = useTranslation()
  return (
    <section role="status" data-testid="aviso-dos-pasos-admin"
      className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-[14px] border border-hc-n-200 bg-hc-warning-bg p-3.5">
      <div className="min-w-0 flex-1 basis-64">
        <p className="text-sm font-semibold text-hc-warning">{t('panelPlataforma.dosPasos.titulo')}</p>
        <p className="text-[13px] text-hc-warning">
          {t('panelPlataforma.dosPasos.texto', { fecha: fechaLimite(aviso.hasta, i18n.language) })}{' '}
          {aviso.dias === 0 ? t('panelPlataforma.dosPasos.hoy') : t('panelPlataforma.dosPasos.dias', { dias: aviso.dias })}
        </p>
      </div>
      <Link to="/perfil?vista=seguridad"
        className="inline-flex min-h-11 shrink-0 items-center rounded-[12px] bg-hc-primary-boton px-4 text-sm font-semibold text-white hover:bg-hc-primary-boton-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600">
        {t('panelPlataforma.dosPasos.boton')}
      </Link>
    </section>
  )
}

/** Aviso de la gracia del 2FA obligatorio. Con la política apagada el servidor no manda la fecha y no se dibuja nada. */
export default function AvisoDosPasosAdmin() {
  const [aviso, setAviso] = useState<AvisoDosPasos | null>(null)
  useEffect(() => {
    let cancelado = false
    authService.get2FAStatus()
      .then(({ data }) => { if (!cancelado) setAviso(leerAvisoDosPasos(data)) })
      .catch((err: unknown) => console.error(err))
    return () => { cancelado = true }
  }, [])
  return aviso ? <TarjetaAvisoDosPasos aviso={aviso} /> : null
}
