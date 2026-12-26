import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import QrLocal from './QrLocal'
import { BotonModalCuenta, CampoModalCuenta, ContenedorModalCuenta, ErrorModalCuenta, TextoModalCuenta } from './PiezasModalCuenta'
import { authService } from '@/services/authService'
import { mensajeErrorApi } from './perfilHelpers'
import {
  cierreBloqueado, claveAgrupada, codigoCompleto, esSesionVencida, destinoTrasElevar, leerActivacion,
  leerCodigosRecuperacion, leerSecretoTotp, pideVolverAlCodigoCorreo, leerSesionAdmin, pasoTrasIniciar, soloCodigo, type PasoElevar, type SecretoTotp,
} from './elevarAdmin'
import type { AuthResponse } from '@/types/auth'

/**
 * «Entrar como administrador»: la cuenta ADMIN que entró con Google (solo comprador) sube a sesión de administración
 * con el código de una app de autenticación (Google Authenticator, Microsoft Authenticator…).
 * Si todavía no hay app: código por correo -> QR -> código de la app -> códigos de recuperación -> entrar.
 */
export default function ElevarAdminModal({ open, onClose, onSesion, onVolverEntrar, figma = false }: {
  open: boolean
  onClose: () => void
  /** Recibe la sesión ADMIN y el destino: el padre la guarda como un login normal y navega. */
  onSesion: (auth: AuthResponse, destino: string) => void
  /** Sesión de comprador vencida: cierra la sesión y lleva a entrar de nuevo con Google. */
  onVolverEntrar?: () => void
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
  // El código del correo se verifica al pedir el QR y se canjea al activar la app: se guarda solo en memoria.
  const codigoCorreoRef = useRef('')

  const limpiar = useCallback(() => {
    setCodigo(''); setRecuperacion(''); setError(''); setSecreto(null); setCodigosRecuperacion([])
    sesionPendiente.current = null
    codigoCorreoRef.current = ''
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
        if (esSesionVencida(err)) { setPaso('sesionVencida'); return }
        setPaso('codigo')
        setError(mensajeErrorApi(err) ?? tRef.current('cuentaElevadaGoogle.elevarErrorGenerico'))
      })
    return () => { cancelado = true }
  }, [open, limpiar])

  const fallo = (err: unknown) => {
    if (esSesionVencida(err)) { setPaso('sesionVencida'); return }
    setError(mensajeErrorApi(err) || t('cuentaElevadaGoogle.elevarErrorGenerico'))
  }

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
      codigoCorreoRef.current = codigo
      setSecreto(s); setCodigo(''); setPaso('qr')
    } catch (err) { fallo(err) } finally { setCargando(false) }
  }

  const alActivar = async (e: FormEvent) => {
    e.preventDefault()
    if (!codigoCompleto(codigo)) { setError(t('profile.twoFACodeInvalid')); return }
    setCargando(true); setError('')
    try {
      const { data } = await authService.elevarTotpActivar(codigo, codigoCorreoRef.current || undefined)
      const r = leerActivacion(data)
      // La app puede quedar activa sin sesión nueva: los códigos se muestran igual y después se vuelve a entrar.
      const codigos = leerCodigosRecuperacion(data)
      if (!r && codigos.length === 0) { setError(t('cuentaElevadaGoogle.elevarErrorGenerico')); return }
      sesionPendiente.current = r?.auth ?? null
      setCodigosRecuperacion(codigos)
      codigoCorreoRef.current = ''
      setPaso('codigosRecuperacion')
    } catch (err) {
      if (pideVolverAlCodigoCorreo(err)) {
        // Faltó, venció o era otro: se vuelve a pedir uno nuevo al correo.
        // El 401 trae la marca: no es sesión vencida, así que el mensaje se muestra sin pasar por fallo().
        codigoCorreoRef.current = ''; setCodigo(''); setSecreto(null)
        setError(mensajeErrorApi(err) || t('cuentaElevadaGoogle.elevarErrorGenerico')); setPaso('correo')
      } else fallo(err)
    } finally { setCargando(false) }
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

  const cerrar = () => {
    if (cierreBloqueado(paso)) { setError(t('profile.twoFACodesKeep')); return }
    onClose()
  }

  const confirmarCodigos = () => {
    if (sesionPendiente.current) entrar(sesionPendiente.current)
    else onVolverEntrar?.()
  }

  const pila = figma ? 'flex flex-col gap-[14px]' : 'space-y-4'
  const campoCodigo = (
    <CampoModalCuenta figma={figma} etiqueta={t('cuentaElevadaGoogle.elevarCodigoApp')} value={codigo}
      onChange={(e) => setCodigo(soloCodigo(e.target.value))}
      maxLength={6} inputMode="numeric" autoComplete="one-time-code" placeholder="000000" required autoFocus />
  )

  return (
    <ContenedorModalCuenta figma={figma} open={open} onClose={cerrar} titulo={t('cuentaElevadaGoogle.elevarTitulo')}>
      {paso === 'cargando' && (
        <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarCargando')}</TextoModalCuenta>
      )}

      {paso === 'sesionVencida' && (
        <div className={pila}>
          <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarSesionVencida')}</TextoModalCuenta>
          <BotonModalCuenta figma={figma} type="button" onClick={() => onVolverEntrar?.()}>
            {t('cuentaElevadaGoogle.elevarVolverEntrar')}
          </BotonModalCuenta>
        </div>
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
          <ErrorModalCuenta figma={figma} texto={error} />
          <BotonModalCuenta figma={figma} onClick={confirmarCodigos}>
            {t('cuentaElevadaGoogle.elevarGuardados')}
          </BotonModalCuenta>
        </div>
      )}
    </ContenedorModalCuenta>
  )
}
