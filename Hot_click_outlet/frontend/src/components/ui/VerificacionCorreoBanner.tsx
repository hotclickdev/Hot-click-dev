import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import { useVerificarCorreoOtp } from '@/hooks/useVerificarCorreoOtp'

/** Aviso persistente (gate suave) mientras el correo del dueño no está verificado. */
export default function VerificacionCorreoBanner() {
  const { t } = useTranslation()
  const correoVerificado = useAuthStore((s) => s.correoVerificado)
  const userEmail = useAuthStore((s) => s.userEmail)
  const [abierto, setAbierto] = useState(false)
  const otp = useVerificarCorreoOtp(userEmail ?? '')
  const envioInicial = useRef(false)

  // Los códigos vencen en 5 min: al abrir el formulario por primera vez se envía uno nuevo
  // (el del registro puede haber vencido). Después solo se reenvía con el botón.
  const alternar = () => {
    if (!abierto && !envioInicial.current) {
      envioInicial.current = true
      void otp.reenviar()
    }
    setAbierto((v) => !v)
  }

  if (correoVerificado || otp.verificado) return null

  const errorId = 'aviso-verif-correo-error'
  const estiloBoton = { background: 'none', border: 'none', cursor: 'pointer', color: 'inherit', minHeight: 44 }
  const focoVisible = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-current'

  return (
    <div
      className="w-full px-4 py-2.5 flex flex-col items-center gap-2 text-sm text-center"
      style={{ background: 'var(--hc-warning-bg, #FDF3DC)', color: 'var(--hc-warning, #9A6700)', borderBottom: '1px solid var(--hc-border)' }}
    >
      <div className="flex flex-wrap items-center justify-center gap-2">
        <span role="status">{t('comprador.app.verificaCorreo')}</span>
        <button
          type="button"
          onClick={alternar}
          aria-expanded={abierto}
          aria-controls={abierto ? 'verif-correo-form' : undefined}
          className={`font-semibold underline ${focoVisible}`}
          style={estiloBoton}
        >
          {abierto ? t('comprador.app.ocultar') : t('comprador.app.verificarAhora')}
        </button>
      </div>
      {abierto ? (
        <form id="verif-correo-form" onSubmit={otp.verificar} className="flex flex-wrap items-center justify-center gap-2">
          <input
            type="text" inputMode="numeric" pattern="[0-9]*" maxLength={6}
            aria-label={t('comprador.app.codigo6')}
            autoComplete="one-time-code"
            placeholder={t('comprador.app.codigo6')}
            value={otp.codigoVerif}
            onChange={(e) => otp.setCodigoVerif(e.target.value.replace(/\D/g, '').slice(0, 6))}
            aria-invalid={otp.error ? true : undefined}
            aria-describedby={otp.error ? errorId : undefined}
            className="px-2 py-1 rounded-md text-center"
            style={{ border: '1px solid var(--hc-border)', color: 'var(--hc-text)', background: 'var(--hc-surface)', fontSize: '16px' }}
          />
          <button
            type="submit"
            disabled={otp.loading || otp.codigoVerif.length !== 6}
            className={`font-semibold underline disabled:opacity-50 ${focoVisible}`}
            style={estiloBoton}
          >
            {otp.loading ? t('comprador.app.verificando') : t('comprador.app.confirmar')}
          </button>
          <button
            type="button"
            onClick={() => void otp.reenviar()}
            disabled={otp.reenvioLoad || otp.segundosReenvio > 0}
            className={`underline disabled:opacity-50 ${focoVisible}`}
            style={estiloBoton}
          >
            {otp.reenvioLoad
              ? t('comprador.app.enviando')
              : otp.segundosReenvio > 0
                ? t('comprador.app.reenviarEn', { s: otp.segundosReenvio })
                : t('comprador.app.reenviarCodigo')}
          </button>
          {otp.aviso ? <span className="w-full text-xs" role="status">{otp.aviso}</span> : null}
          {otp.error ? <span id={errorId} role="alert" className="w-full text-xs">{otp.error}</span> : null}
        </form>
      ) : null}
    </div>
  )
}
