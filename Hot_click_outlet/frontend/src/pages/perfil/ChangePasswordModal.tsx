import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { BotonModalCuenta, CampoModalCuenta, ContenedorModalCuenta, ErrorModalCuenta } from './PiezasModalCuenta'
import useAuthStore from '@/store/authStore'
import { useToast } from '@/components/ui/Toast'
import { authService } from '@/services/authService'
import { mensajeErrorApi } from './perfilHelpers'
import { revisarCambioContrasena } from './cambiarContrasena'

export default function ChangePasswordModal({
  open, onClose, refreshToken, figma = false,
}: {
  open: boolean
  /** Solo comprador: hoja inferior y campos de Figma. ⚠️ COMPARTIDO, sin `figma` queda igual. */
  figma?: boolean
  onClose: () => void
  refreshToken: string | null
}) {
  const [actual, setActual] = useState('')
  const [nueva, setNueva] = useState('')
  const [confirm, setConfirm] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const enviando = useRef(false)
  const montado = useRef(true)
  // En React 18 <StrictMode> el cleanup inicial corre y el re-montaje no repone la referencia.
  useEffect(() => {
    montado.current = true
    return () => { montado.current = false }
  }, [])
  const toast = useToast()
  const logout = useAuthStore((s) => s.logout)
  const navigate = useNavigate()
  const { t } = useTranslation()

  const reset = () => { setActual(''); setNueva(''); setConfirm(''); setError('') }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (enviando.current) return
    const falta = revisarCambioContrasena(nueva, confirm, t)
    if (falta) { setError(falta); return }
    setError('')
    enviando.current = true
    setLoading(true)
    try {
      await authService.changePassword(actual, nueva, refreshToken as string)
      if (montado.current) reset()
      toast({ message: t('profile.passwordUpdated'), type: 'success' })
      logout()
      navigate('/login')
    } catch (err: unknown) {
      if (montado.current) {
        const msg = mensajeErrorApi(err)
        setError(typeof msg === 'string' && msg ? msg : t('profile.passwordError'))
      }
    } finally {
      enviando.current = false
      if (montado.current) setLoading(false)
    }
  }

  return (
    <ContenedorModalCuenta figma={figma} open={open}
      onClose={() => { if (!loading) { onClose(); reset() } }}
      titulo={t('profile.changePassword')}>
      <form onSubmit={handleSubmit} className={figma ? 'flex flex-col gap-[14px]' : 'space-y-4'}>
        <CampoModalCuenta figma={figma} etiqueta={t('profile.currentPassword')} type="password" value={actual}
          onChange={(e) => { setActual(e.target.value); setError('') }} required autoFocus autoComplete="current-password" />
        <CampoModalCuenta figma={figma} etiqueta={t('profile.newPassword')} type="password" value={nueva}
          onChange={(e) => { setNueva(e.target.value); setError('') }} required autoComplete="new-password" />
        <CampoModalCuenta figma={figma} etiqueta={t('profile.confirmPassword')} type="password" value={confirm}
          onChange={(e) => { setConfirm(e.target.value); setError('') }} required autoComplete="new-password" />
        <ErrorModalCuenta figma={figma} texto={error} />
        {figma
          ? <p className="text-[12px] leading-4 text-hc-n-600">{t('profile.passwordWarning')}</p>
          : <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('profile.passwordWarning')}</p>}
        <BotonModalCuenta figma={figma} type="submit" loading={loading}>{t('profile.updatePassword')}</BotonModalCuenta>
      </form>
    </ContenedorModalCuenta>
  )
}
