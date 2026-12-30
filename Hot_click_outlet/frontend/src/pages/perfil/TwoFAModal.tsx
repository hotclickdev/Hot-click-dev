import { useState, useEffect, type FormEvent } from 'react'
import { motion, AnimatePresence } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { BotonModalCuenta, CampoModalCuenta, ContenedorModalCuenta, ErrorModalCuenta, TextoModalCuenta } from './PiezasModalCuenta'
import { useToast } from '@/components/ui/Toast'
import { authService } from '@/services/authService'
import { mensajeErrorApi, textoCampoApi } from './perfilHelpers'
import QrLocal from './QrLocal'
import { cierreBloqueado, codigoCompleto, leerActivacion, leerCodigosRecuperacion, pideCodigoCorreo, soloCodigo } from './elevarAdmin'
import useAuthStore from '@/store/authStore'

type Paso2FA = 'info' | 'qr' | 'codigos' | 'disable'

export default function TwoFAModal({
  open, onClose, enabled, onToggle, figma = false,
}: {
  open: boolean
  /** Solo comprador: hoja inferior y campos de Figma. ⚠️ COMPARTIDO, sin `figma` queda igual. */
  figma?: boolean
  onClose: () => void
  /** La app (TOTP) está activa. El código por correo no cuenta: con solo correo se puede agregar la app. */
  enabled: boolean
  onToggle: (val: boolean) => void
}) {
  const [step, setStep] = useState<Paso2FA>('info')
  const [qrUri, setQrUri] = useState('')
  const [code, setCode] = useState('')
  const [contrasena, setCont] = useState('')
  // Primera app de un ADMIN con el 2FA obligatorio: activar pide además el código que llegó al correo.
  const [conCorreo, setConCorreo] = useState(false)
  const [codigoCorreo, setCodigoCorreo] = useState('')
  const [codigos, setCodigos] = useState<string[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const toast = useToast()
  const { t } = useTranslation()
  const login = useAuthStore((s) => s.login)

  useEffect(() => {
    /* eslint-disable react-hooks/set-state-in-effect -- reset al abrir, igual que el modal original */
    if (open) setStep(enabled ? 'disable' : 'info')
    setCode(''); setCont(''); setError(''); setQrUri(''); setCodigos([]); setConCorreo(false); setCodigoCorreo('')
    /* eslint-enable react-hooks/set-state-in-effect */
  }, [open, enabled])

  // `onToggle` cambia `enabled` y reinicia el modal: con los códigos en pantalla se avisa recién al confirmarlos.
  const confirmarCodigos = () => { onToggle(true); onClose() }
  const cerrar = () => {
    if (cierreBloqueado(step)) { setError(t('profile.twoFACodesKeep')); return }
    onClose()
  }

  const handleSetup = async () => {
    setLoading(true); setError('')
    try {
      if (!contrasena) { setError(t('profile.twoFASetupPwdRequired')); setLoading(false); return }
      const { data } = await authService.setup2FA(contrasena)
      setQrUri(textoCampoApi(data, 'qrUri') ?? '')
      setConCorreo(pideCodigoCorreo(data))
      setStep('qr')
    } catch (err: unknown) {
      const msg = mensajeErrorApi(err)
      setError(typeof msg === 'string' && msg ? msg : t('profile.twoFASetupError'))
    } finally { setLoading(false) }
  }

  const handleActivate = async (e: FormEvent) => {
    e.preventDefault()
    if (!codigoCompleto(code) || (conCorreo && !codigoCompleto(codigoCorreo))) { setError(t('profile.twoFACodeInvalid')); return }
    setLoading(true); setError('')
    try {
      const { data } = await authService.activate2FA(code, contrasena, conCorreo ? codigoCorreo : undefined)
      // Cuenta ADMIN con la política encendida: el servidor cortó las sesiones anteriores y manda la nueva.
      const sesion = leerActivacion(data)?.auth
      if (sesion) login(sesion)
      toast({ message: t('profile.twoFAActivated'), type: 'success' })
      const nuevos = leerCodigosRecuperacion(data)
      if (nuevos.length > 0) { setCodigos(nuevos); setStep('codigos'); return }
      onToggle(true); onClose()
    } catch (err: unknown) {
      const msg = mensajeErrorApi(err)
      setError(typeof msg === 'string' && msg ? msg : t('profile.twoFACodeError'))
    } finally { setLoading(false) }
  }

  const handleDisable = async (e: FormEvent) => {
    e.preventDefault()
    if (!contrasena || code.length !== 6) { setError(t('profile.twoFADisableRequired')); return }
    setLoading(true); setError('')
    try {
      await authService.disable2FA(contrasena, code)
      toast({ message: t('profile.twoFADeactivated'), type: 'info' })
      onToggle(false); onClose()
    } catch (err: unknown) {
      const msg = mensajeErrorApi(err)
      setError(typeof msg === 'string' && msg ? msg : t('profile.twoFADisableError'))
    } finally { setLoading(false) }
  }

  const pila = figma ? 'flex flex-col gap-[14px]' : 'space-y-4'
  const errorPaso = figma
    ? <ErrorModalCuenta figma texto={error} />
    : (error ? <p className="text-sm" style={{ color: 'var(--hc-danger)' }}>{error}</p> : null)

  return (
    <ContenedorModalCuenta figma={figma} open={open} onClose={cerrar} titulo={t('profile.twoFactor')}>
      <AnimatePresence mode="wait">
        {step === 'info' && (
          <motion.div key="info" initial={{ opacity: 0 }} animate={{ opacity: 1 }} className={pila}>
            <form onSubmit={(e) => { e.preventDefault(); void handleSetup() }} className={pila}>
              <TextoModalCuenta figma={figma}>{t('profile.twoFASetupInfo')}</TextoModalCuenta>
              <CampoModalCuenta figma={figma} etiqueta={t('profile.passwordLabel')} type="password" value={contrasena}
                onChange={(e) => setCont(e.target.value)} required autoComplete="current-password" />
              {errorPaso}
              <BotonModalCuenta figma={figma} type="submit" loading={loading}>{t('profile.twoFASetupBtn')}</BotonModalCuenta>
            </form>
          </motion.div>
        )}
        {step === 'qr' && (
          <motion.div key="qr" initial={{ opacity: 0 }} animate={{ opacity: 1 }}>
            <form onSubmit={handleActivate} className={pila}>
              <TextoModalCuenta figma={figma}>{t('profile.twoFAQrInfo')}</TextoModalCuenta>
              {qrUri && (
                <div className="flex justify-center py-3">
                  <QrLocal valor={qrUri} alt="QR 2FA" size={180} />
                </div>
              )}
              {conCorreo && (
                <>
                  <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarCorreoEnviado')}</TextoModalCuenta>
                  <CampoModalCuenta figma={figma} etiqueta={t('cuentaElevadaGoogle.elevarCodigoCorreo')} value={codigoCorreo}
                    onChange={(e) => setCodigoCorreo(soloCodigo(e.target.value))}
                    maxLength={6} inputMode="numeric" autoComplete="off" placeholder="000000" required />
                </>
              )}
              <CampoModalCuenta figma={figma} value={code}
                etiqueta={conCorreo ? t('cuentaElevadaGoogle.elevarCodigoApp') : t('profile.twoFACodeLabel')}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                maxLength={6} inputMode="numeric" autoComplete="one-time-code" placeholder="000000" required />
              {errorPaso}
              <BotonModalCuenta figma={figma} type="submit" loading={loading}>{t('profile.twoFAActivateBtn')}</BotonModalCuenta>
            </form>
          </motion.div>
        )}
        {step === 'codigos' && (
          <motion.div key="codigos" initial={{ opacity: 0 }} animate={{ opacity: 1 }} className={pila}>
            <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarRecuperacionTitulo')}</TextoModalCuenta>
            <ul className="grid grid-cols-2 gap-2 rounded-xl border p-3 font-mono text-sm"
              style={{ borderColor: 'var(--hc-border)', backgroundColor: 'var(--hc-surface)', color: 'var(--hc-text)' }}>
              {codigos.map((c) => <li key={c} className="select-all text-center">{c}</li>)}
            </ul>
            <TextoModalCuenta figma={figma}>{t('cuentaElevadaGoogle.elevarRecuperacionAviso')}</TextoModalCuenta>
            {errorPaso}
            <BotonModalCuenta figma={figma} type="button" onClick={confirmarCodigos}>{t('profile.twoFACodesSaved')}</BotonModalCuenta>
          </motion.div>
        )}
        {step === 'disable' && (
          <motion.div key="disable" initial={{ opacity: 0 }} animate={{ opacity: 1 }}>
            <form onSubmit={handleDisable} className={pila}>
              <TextoModalCuenta figma={figma}>{t('profile.twoFADisableInfo')}</TextoModalCuenta>
              <CampoModalCuenta figma={figma} etiqueta={t('profile.passwordLabel')} type="password" value={contrasena}
                onChange={(e) => setCont(e.target.value)} required autoFocus autoComplete="current-password" />
              <CampoModalCuenta figma={figma} etiqueta={t('profile.twoFAAuthCode')} value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                maxLength={6} inputMode="numeric" autoComplete="one-time-code" placeholder="000000" required />
              {errorPaso}
              <BotonModalCuenta figma={figma} type="submit" loading={loading} peligro>
                {t('profile.twoFADeactivateBtn')}
              </BotonModalCuenta>
            </form>
          </motion.div>
        )}
      </AnimatePresence>
    </ContenedorModalCuenta>
  )
}
