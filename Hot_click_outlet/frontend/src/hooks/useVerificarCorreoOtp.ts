import { useState, type FormEvent } from 'react'
import { authService } from '@/services/authService'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorAuth } from '@/pages/auth/authHelpers'
import useAuthStore from '@/store/authStore'
import i18n from '@/i18n'

/** Verificación de correo por OTP, reutilizable fuera del flujo de EmprendimientoForm. */
export function useVerificarCorreoOtp(correo: string) {
  const toast = useToast()
  const setCorreoVerificado = useAuthStore((s) => s.setCorreoVerificado)

  const [loading, setLoading] = useState(false)
  const [reenvioLoad, setReenvioLoad] = useState(false)
  const [otpFalló, setOtpFalló] = useState(false)
  const [error, setError] = useState('')
  const [aviso, setAviso] = useState('')
  const [codigoVerif, setCodigoVerif] = useState('')
  const [verificado, setVerificado] = useState(false)

  const verificar = async (e: FormEvent) => {
    e.preventDefault(); setError('')
    if (!codigoVerif.trim()) { setError('Ingresá el código de verificación'); return }
    setLoading(true)
    try {
      await authService.verificarCorreoNegocio(correo, codigoVerif.trim())
      setCorreoVerificado(true)
      setVerificado(true)
      toast({ message: '¡Correo verificado!', type: 'success' })
    } catch (err: unknown) {
      setError(mensajeErrorAuth(err, 'Código incorrecto o expirado') || 'Código incorrecto o expirado')
    } finally { setLoading(false) }
  }

  const reenviar = async () => {
    setReenvioLoad(true); setError(''); setAviso('')
    try {
      await authService.reenviarCodigoNegocio()
      setOtpFalló(false)
      setCodigoVerif('')
      setAviso(i18n.t('comprador.app.codigoNuevoEnviado', { correo }))
      toast({ message: `Código reenviado a ${correo}`, type: 'success' })
    } catch (err: unknown) {
      setAviso('')
      const msg = mensajeErrorAuth(err, 'Error al reenviar el código') || 'Error al reenviar el código'
      setError(msg)
      toast({ message: msg, type: 'error' })
    } finally { setReenvioLoad(false) }
  }

  return {
    loading, reenvioLoad, otpFalló, error, aviso, codigoVerif, verificado,
    setCodigoVerif, setOtpFalló, verificar, reenviar,
  }
}
