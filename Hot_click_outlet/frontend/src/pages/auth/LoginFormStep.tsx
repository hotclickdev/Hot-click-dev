import { useRef, useState, type Dispatch, type FormEvent, type ReactNode, type RefObject, type SetStateAction } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Turnstile } from '@marsidev/react-turnstile'
import SocialLoginButtons from '@/components/auth/SocialLoginButtons'
import MarcaComprador from '@/components/comprador/header/MarcaComprador'
import { isValidEmail } from '@/utils/validators'
import { tomarAvisoOtroDispositivo, tomarAvisoTodas } from '@/utils/avisoSesionCerrada'
import { tomarAvisoErrorSso } from '../sso/avisoErrorSso'
import { IcoBandeja, IcoCamion, IcoCandado, IcoCorazon, IcoSobre } from '../perfil/cuenta/iconosCuenta'
import CampoCuenta from './CampoCuenta'
import { CLASE_ENTRADA } from './claseEntradaCuenta'
import type { TurnstileInstance } from '@marsidev/react-turnstile'

type LoginFormStepProps = {
  correo: string
  setCorreo: Dispatch<SetStateAction<string>>
  contrasena: string
  setContrasena: Dispatch<SetStateAction<string>>
  error: string
  needsVerification: boolean
  needsPasswordReset: boolean
  resendLoading: boolean
  /** Segundos restantes antes de poder reenviar el correo de verificación. */
  verifCooldown?: number
  loading: boolean
  turnstileToken: string
  turnstileRef: RefObject<TurnstileInstance | null>
  turnstileSiteKey: string | undefined
  clerkEnabled: boolean
  setTurnstileToken: Dispatch<SetStateAction<string>>
  onSubmit: (e: FormEvent) => void
  onResendVerification: () => void
  onIngresarCodigo: () => void
  onForgot: () => void
}

type PasoLogin = 'correo' | 'contrasena'

const BENEFICIOS: { icono: ReactNode; clave: string }[] = [
  { icono: <IcoCamion size={18} />, clave: 'login.beneficio1' },
  { icono: <IcoBandeja size={18} />, clave: 'login.beneficio2' },
  { icono: <IcoCorazon size={18} />, clave: 'login.beneficio3' },
]

/**
 * Ingresar: Figma `28:1143` ("Ingresá o creá tu cuenta"). El frame solo dibuja el correo; la contraseña que exige el
 * inicio de sesión aparece al pulsar "Continuar" (paso sin frame en Figma: REQUIRES_DESIGN_REFERENCE) y no cambia la lógica.
 */
export default function LoginFormStep({
  correo, setCorreo, contrasena, setContrasena,
  error, needsVerification, needsPasswordReset,
  resendLoading, verifCooldown = 0, loading, turnstileToken,
  turnstileRef, turnstileSiteKey, clerkEnabled,
  setTurnstileToken, onSubmit, onResendVerification, onIngresarCodigo, onForgot,
}: LoginFormStepProps) {
  const { t } = useTranslation()
  const [paso, setPaso] = useState<PasoLogin>('correo')
  const [errorCorreo, setErrorCorreo] = useState('')
  const [sesionCerradaOtroDispositivo] = useState(() => tomarAvisoOtroDispositivo())
  const [sesionesCerradasTodas] = useState(() => tomarAvisoTodas())
  const [errorGoogle] = useState(() => tomarAvisoErrorSso())
  const claveRef = useRef<HTMLInputElement>(null)

  const continuar = (e: FormEvent) => {
    e.preventDefault()
    const normalizado = correo.trim()
    if (!isValidEmail(normalizado)) { setErrorCorreo(t('login.correoInvalido')); return }
    setCorreo(normalizado)
    setErrorCorreo('')
    setPaso('contrasena')
    setTimeout(() => claveRef.current?.focus(), 0)
  }

  const enviar = (e: FormEvent) => {
    if (paso === 'correo') { continuar(e); return }
    onSubmit(e)
  }

  const bloqueado = loading || (paso === 'contrasena' && !!turnstileSiteKey && !turnstileToken)
  const mensaje = errorCorreo || (paso === 'contrasena' ? error : '')

  return (
    <div className="flex flex-1 flex-col leading-[normal]">
      <div className="flex flex-col gap-[10px] px-4 pb-2 pt-7">
        <div className="flex h-9 items-center"><MarcaComprador tamano="escritorio" /></div>
        <h1 className="font-display text-[24px] font-bold leading-[30px] text-hc-n-900">{t('login.bienvenidaTitulo')}</h1>
        <p className="text-[14px] leading-5 text-hc-n-600">{t('login.bienvenidaTexto')}</p>
      </div>

      <ul className="flex flex-col gap-[10px] px-4 pb-2 pt-[10px]">
        {BENEFICIOS.map((b) => (
          <li key={b.clave} className="flex items-center gap-3">
            <span className="flex size-9 shrink-0 items-center justify-center rounded-[10px] bg-hc-blue-50 text-hc-blue-600">{b.icono}</span>
            <span className="text-[14px] font-medium text-hc-n-900">{t(b.clave)}</span>
          </li>
        ))}
      </ul>

      <form onSubmit={enviar} noValidate className="flex flex-col gap-3 px-4 pb-2 pt-[18px]">
        {sesionCerradaOtroDispositivo && (
          <p role="status" className="rounded-[10px] bg-hc-blue-50 px-3 py-[10px] text-[13px] leading-[18px] text-hc-blue-600">
            {t('login.sesionCerradaOtroDispositivo')}
          </p>
        )}
        {sesionesCerradasTodas && (
          <p role="status" className="rounded-[10px] bg-hc-blue-50 px-3 py-[10px] text-[13px] leading-[18px] text-hc-blue-600">
            {t('cerrarTodasSesiones.avisoLogin')}
          </p>
        )}
        {errorGoogle && (
          <div role="alert" className="rounded-[10px] bg-[color-mix(in_srgb,var(--hc-danger)_7%,transparent)] px-3 py-[10px] text-[13px] leading-[18px] text-hc-danger">
            {errorGoogle}
          </div>
        )}
        {clerkEnabled && (
          <>
            <SocialLoginButtons mode="signIn" variante="figma" />
            <div className="flex items-center gap-[10px]">
              <span className="h-px flex-1 bg-hc-n-400" />
              <span className="text-[12px] text-hc-n-600">{t('login.conCorreo')}</span>
              <span className="h-px flex-1 bg-hc-n-400" />
            </div>
          </>
        )}

        <CampoCuenta id="login-correo" etiqueta={t('login.email')} icono={<IcoSobre size={18} />}>
          <input
            id="login-correo"
            type="email"
            value={correo}
            onChange={(e) => { setCorreo(e.target.value); setErrorCorreo('') }}
            placeholder={t('login.correoEjemplo')}
            maxLength={150}
            autoComplete="email"
            readOnly={paso === 'contrasena'}
            className={CLASE_ENTRADA}
          />
        </CampoCuenta>

        {paso === 'contrasena' && (
          <CampoCuenta id="login-clave" etiqueta={t('login.password')} icono={<IcoCandado size={18} />}>
            <input
              id="login-clave"
              ref={claveRef}
              type="password"
              value={contrasena}
              onChange={(e) => setContrasena(e.target.value)}
              placeholder="••••••••"
              maxLength={128}
              required
              autoComplete="current-password"
              className={CLASE_ENTRADA}
            />
          </CampoCuenta>
        )}

        {mensaje && (
          <div role="alert" className="flex flex-col gap-2 rounded-[10px] bg-[color-mix(in_srgb,var(--hc-danger)_7%,transparent)] px-3 py-[10px] text-[13px] leading-[18px] text-hc-danger">
            {mensaje}
            {paso === 'contrasena' && needsVerification && (
              <button type="button" onClick={onIngresarCodigo} className="self-start text-[12px] font-semibold text-hc-blue-600">
                {t('login.ingresarCodigo')}
              </button>
            )}
            {paso === 'contrasena' && needsVerification && (
              <button type="button" onClick={onResendVerification} disabled={resendLoading || verifCooldown > 0} className="self-start text-[12px] font-semibold text-hc-blue-600 disabled:opacity-60">
                {resendLoading ? t('login.sending') : verifCooldown > 0 ? t('login.reenviarEn', { s: verifCooldown }) : t('login.resendVerification')}
              </button>
            )}
            {paso === 'contrasena' && needsPasswordReset && (
              <button type="button" onClick={onForgot} className="self-start text-[12px] font-semibold text-hc-blue-600">{t('login.recoverByEmail')}</button>
            )}
          </div>
        )}

        {turnstileSiteKey && (
          <Turnstile
            ref={turnstileRef}
            siteKey={turnstileSiteKey}
            onSuccess={setTurnstileToken}
            onError={() => setTurnstileToken('')}
            onExpire={() => setTurnstileToken('')}
            options={{ appearance: 'invisible' as 'always' }}
          />
        )}

        <button
          type="submit"
          disabled={bloqueado}
          className="flex w-full items-center justify-center rounded-[12px] bg-hc-primary-boton px-4 py-[13px] text-[14px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:cursor-not-allowed disabled:bg-hc-primary-boton-inactivo"
        >
          {loading ? t('common.loading') : paso === 'correo' ? t('login.continuar') : t('login.ingresar')}
        </button>

        <button type="button" onClick={onForgot} className="self-start text-[13px] font-semibold text-hc-blue-600 hover:underline">
          {t('login.forgotPassword')}
        </button>

        {paso === 'contrasena' && (
          <p className="text-[13px] text-hc-n-600">
            <button type="button" onClick={() => { setPaso('correo'); setContrasena('') }} className="font-semibold text-hc-blue-600 hover:underline">{t('login.cambiarCorreo')}</button>
            {' · '}
            {t('login.sinCuenta')}{' '}
            <Link to="/registro" className="font-semibold text-hc-blue-600 hover:underline">{t('login.crearUna')}</Link>
          </p>
        )}

        <p className="text-center text-[12px] leading-4 text-hc-n-600">{t('login.terminos')}</p>
      </form>

      <div className="mt-auto px-4 pb-[28px] pt-8">
        <Link to="/" className="block text-center text-[14px] font-semibold text-hc-blue-600 hover:underline">{t('login.invitado')}</Link>
      </div>
    </div>
  )
}
