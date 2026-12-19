import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import QRCode from 'qrcode'
import { BotonModalCuenta, CampoModalCuenta, ContenedorModalCuenta, ErrorModalCuenta, TextoModalCuenta } from './PiezasModalCuenta'
import { authService } from '@/services/authService'
import { mensajeErrorApi } from './perfilHelpers'
import {
  claveAgrupada, codigoCompleto, destinoTrasElevar, leerActivacion, leerSecretoTotp, leerSesionAdmin,
  pasoTrasIniciar, soloCodigo, type PasoElevar, type SecretoTotp,
} from './elevarAdmin'
import type { AuthResponse } from '@/types/auth'

/** Imagen del QR generada en el navegador: el secreto del 2FA nunca sale a un servicio de terceros. */
function QrLocal({ valor, alt }: { valor: string; alt: string }) {
  const [src, setSrc] = useState<string | null>(null)
  useEffect(() => {
    let cancelado = false
    QRCode.toDataURL(valor, { width: 192, margin: 2, color: { dark: '#000000', light: '#ffffff' } })
      .then((url) => { if (!cancelado) setSrc(url) })
      .catch(() => { if (!cancelado) setSrc(null) })
    return () => { cancelado = true }
  }, [valor])
  // Fondo blanco fijo: un QR necesita contraste propio, también en modo oscuro.
  if (!src) return <div className="size-48 animate-pulse rounded-xl" style={{ backgroundColor: 'var(--hc-border)' }} aria-hidden />
  return <img src={src} alt={alt} width={192} height={192} className="rounded-xl border" style={{ borderColor: 'var(--hc-border)' }} />
}

/**
 * «Entrar como administrador»: la cuenta ADMIN que entró con Google (solo comprador) sube a sesión de administración
 * con el código de una app de autenticación (Google Authenticator, Microsoft Authenticator…).
 * Si todavía no hay app: código por correo -> QR -> código de la app -> códigos de recuperación -> entrar.
 */
export default function ElevarAdminModal({ open, onClose, onSesion, figma = false }: {
  open: boolean
  onClose: () => void
  /** Recibe la sesión ADMIN y el destino: el padre la guarda como un login normal y navega. */
  onSesion: (auth: AuthResponse, destino: string) => void
  figma?: boolean
}) {
  const { t } = useTranslation()
  const tRef = useRef(t)
  const [paso, setPaso] = useState<PasoElevar>('cargando')
  const [codigo, setCodigo] = useState('')
  const [recuperacion, setRecuperacion] = useState('')
  const [secreto, setSecreto] = useState<SecretoTotp | null>(null)
  const [codigosRecuperacion, setCodigosRecuperacion] = useState<string[]>([])
  const [error, setError] = useState('')
  const [cargando, setCargando] = useState(false)
  // La sesión ADMIN queda aparte hasta que se confirmen los códigos de recuperación (se ven una sola vez).
  const sesionPendiente = useRef<AuthResponse | null>(null)

  const limpiar = useCallback(() => {
    setCodigo(''); setRecuperacion(''); setError(''); setSecreto(null); setCodigosRecuperacion([])
    sesionPendiente.current = null
  }, [])

  useEffect(() => {
    if (!open) return
    let cancelado = false
    /* eslint-disable react-hooks/set-state-in-effect -- reset al abrir, igual que TwoFAModal */
    limpiar()
    setPaso('cargando')
    /* eslint-enable react-hooks/set-state-in-effect */
    authService.elevarIniciar()
      .then(({ data }) => {
        if (cancelado) return
        setPaso(pasoTrasIniciar(data) ?? 'codigo')
      })
      .catch((err: unknown) => {
        if (cancelado) return
        setPaso('codigo')
        setError(mensajeErrorApi(err) ?? tRef.current('cuentaElevadaGoogle.elevarErrorGenerico'))
      })
    return () => { cancelado = true }
  }, [open, limpiar])

  const fallo = (err: unknown) => setError(mensajeErrorApi(err) || t('cuentaElevadaGoogle.elevarErrorGenerico'))

  const entrar = (auth: AuthResponse) => { onSesion(auth, destinoTrasElevar(auth)) }

  const enviarCodigoCorreo = async () => {
    setCargando(true); setError('')
    try {
      await authService.elevarCodigoCorreo()
      setCodigo('')
      setPaso('verificarCorreo')
    } catch (err) { fallo(err) } finally { setCargando(false) }
  }

  const alVerificarCorreo = async (e: FormEvent) => {
    e.preventDefault()
    if (!codigoCompleto(codigo)) { setError(t('profile.twoFACodeInvalid')); return }
    setCargando(true); setError('')
    try {
      const { data } = await authService.elevarTotpSetup(codigo)
      const s = leerSecretoTotp(data)
      if (!s) { setError(t('cuentaElevadaGoogle.elevarErrorGenerico')); return }
      setSecreto(s); setCodigo(''); setPaso('qr')
    } catch (err) { fallo(err) } finally { setCargando(false) }
  }

  const alActivar = async (e: FormEvent) => {
    e.preventDefault()
    if (!codigoCompleto(codigo)) { setError(t('profile.twoFACodeInvalid')); return }
    setCargando(true); setError('')
    try {
      const { data } = await authService.elevarTotpActivar(codigo)
      const r = leerActivacion(data)
      if (!r) { setError(t('cuentaElevadaGoogle.elevarErrorGenerico')); return }
      sesionPendiente.current = r.auth
      setCodigosRecuperacion(r.recoveryCodes)
      setPaso('codigosRecuperacion')
    } catch (err) { fallo(err) } finally { setCargando(false) }
  }

  const alVerificarApp = async (e: FormEvent) => {
    e.preventDefault()
    const usaRecuperacion = paso === 'recuperacion'
    if (usaRecuperacion ? !recuperacion.trim() : !codigoCompleto(codigo)) {
      setError(usaRecuperacion ? t('login.recoveryCodePrompt') : t('profile.twoFACodeInvalid'))
      return
    }
    setCargando(true); setError('')
    try {
      const { data } = usaRecuperacion
        ? await authService.elevarVerificar(undefined, recuperacion.trim())
        : await authService.elevarVerificar(codigo)
      const auth = leerSesionAdmin(data)
      if (!auth) { setError(t('cuentaElevadaGoogle.elevarErrorGenerico')); return }
      entrar(auth)
    } catch (err) {
      fallo(err)
      if (usaRecuperacion) setRecuperacion(''); else setCodigo('')
    } finally { setCargando(false) }
  }

  const pila = figma ? 'flex flex-col gap-[14px]' : 'space-y-4'
  const campoCodigo = (
    <CampoModalCuenta figma={figma} etiqueta={t('cuentaElevadaGoogle.elevarCodigoApp')} value={codigo}
      onChange={(e) => setCodigo(soloCodigo(e.target.value))}
      maxLength={6} inputMode="numeric" autoComplete="one-time-code" placeholder="000000" required autoFocus />
  )

  return (
    <ContenedorModalCuenta figma={figma} open={open} onClose={onClose} titulo={t('cuentaElevadaGoogle.elevarTitulo')}>
      {paso === 'cargando' && (
        <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarCargando')}</TextoModalCuenta>
      )}

      {(paso === 'codigo' || paso === 'recuperacion') && (
        <form onSubmit={alVerificarApp} className={pila}>
          <TextoModalCuenta figma={figma}>
            {paso === 'codigo' ? t('cuentaElevadaGoogle.elevarCodigoInfo') : t('cuentaElevadaGoogle.elevarRecuperacionInfo')}
          </TextoModalCuenta>
          {paso === 'codigo' ? campoCodigo : (
            <CampoModalCuenta figma={figma} etiqueta={t('login.recoveryCodeLabel')} value={recuperacion}
              onChange={(e) => setRecuperacion(e.target.value.toUpperCase())} placeholder="XXXXX-XXXXX" required autoFocus />
          )}
          <ErrorModalCuenta figma={figma} texto={error} />
          <BotonModalCuenta figma={figma} type="submit" loading={cargando}>{t('cuentaElevadaGoogle.elevarEntrar')}</BotonModalCuenta>
          <button type="button" className="min-h-11 text-sm font-semibold underline" style={{ color: 'var(--hc-accent)' }}
            onClick={() => { setError(''); setPaso(paso === 'codigo' ? 'recuperacion' : 'codigo') }}>
            {paso === 'codigo' ? t('cuentaElevadaGoogle.elevarUsarRecuperacion') : t('cuentaElevadaGoogle.elevarUsarApp')}
          </button>
        </form>
      )}

      {paso === 'correo' && (
        <div className={pila}>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarConfigInfo')}</TextoModalCuenta>
          <ErrorModalCuenta figma={figma} texto={error} />
          <BotonModalCuenta figma={figma} loading={cargando} onClick={() => { void enviarCodigoCorreo() }}>
            {t('cuentaElevadaGoogle.elevarEnviarCodigo')}
          </BotonModalCuenta>
        </div>
      )}

      {paso === 'verificarCorreo' && (
        <form onSubmit={alVerificarCorreo} className={pila}>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarCorreoEnviado')}</TextoModalCuenta>
          <CampoModalCuenta figma={figma} etiqueta={t('cuentaElevadaGoogle.elevarCodigoCorreo')} value={codigo}
            onChange={(e) => setCodigo(soloCodigo(e.target.value))}
            maxLength={6} inputMode="numeric" autoComplete="one-time-code" placeholder="000000" required autoFocus />
          <ErrorModalCuenta figma={figma} texto={error} />
          <BotonModalCuenta figma={figma} type="submit" loading={cargando}>{t('cuentaElevadaGoogle.elevarContinuar')}</BotonModalCuenta>
        </form>
      )}

      {paso === 'qr' && secreto && (
        <form onSubmit={alActivar} className={pila}>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarQrInfo')}</TextoModalCuenta>
          <div className="flex justify-center py-1">
            <QrLocal valor={secreto.qrUri} alt={t('cuentaElevadaGoogle.elevarQrAlt')} />
          </div>
          <div className="rounded-xl border px-3 py-2 text-center"
            style={{ borderColor: 'var(--hc-border)', backgroundColor: 'var(--hc-surface)' }}>
            <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('cuentaElevadaGoogle.elevarClaveManual')}</p>
            <p className="break-all font-mono text-sm font-semibold tracking-wider select-all" style={{ color: 'var(--hc-text)' }}>
              {claveAgrupada(secreto.secret)}
            </p>
          </div>
          {campoCodigo}
          <ErrorModalCuenta figma={figma} texto={error} />
          <BotonModalCuenta figma={figma} type="submit" loading={cargando}>{t('cuentaElevadaGoogle.elevarActivar')}</BotonModalCuenta>
        </form>
      )}

      {paso === 'codigosRecuperacion' && (
        <div className={pila}>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarRecuperacionTitulo')}</TextoModalCuenta>
          <ul className="grid grid-cols-2 gap-2 rounded-xl border p-3 font-mono text-sm"
            style={{ borderColor: 'var(--hc-border)', backgroundColor: 'var(--hc-surface)', color: 'var(--hc-text)' }}>
            {codigosRecuperacion.map((c) => <li key={c} className="select-all text-center">{c}</li>)}
          </ul>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarRecuperacionAviso')}</TextoModalCuenta>
          <BotonModalCuenta figma={figma} onClick={() => { if (sesionPendiente.current) entrar(sesionPendiente.current) }}>
            {t('cuentaElevadaGoogle.elevarGuardados')}
          </BotonModalCuenta>
        </div>
      )}
    </ContenedorModalCuenta>
  )
}
