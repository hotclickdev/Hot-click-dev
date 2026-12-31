import { useEffect, useRef, useState, type FormEvent } from 'react'
import { authService } from '@/services/authService'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorAuth } from '@/pages/auth/authHelpers'
import { crearEnfriamientoReenvio } from '@/hooks/enfriamientoReenvio'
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
  const [segundosReenvio, setSegundosReenvio] = useState(0)

  const enfriamiento = useRef(crearEnfriamientoReenvio())
  const intervaloRef = useRef<ReturnType<typeof setInterval> | null>(null)
  const verificandoRef = useRef(false)
  const reenviandoRef = useRef(false)
  const montadoRef = useRef(true)
  // Cambia con cada correo: una respuesta que llega tarde se compara contra este número y se descarta.
  const generacionRef = useRef(0)

  const detenerTemporizador = () => {
    if (intervaloRef.current) { clearInterval(intervaloRef.current); intervaloRef.current = null }
  }

  const arrancarTemporizador = () => {
    detenerTemporizador()
    if (!montadoRef.current) return
    setSegundosReenvio(enfriamiento.current.faltan())
    intervaloRef.current = setInterval(() => {
      const faltan = enfriamiento.current.faltan()
      setSegundosReenvio(faltan)
      if (faltan <= 0) detenerTemporizador()
    }, 1000)
  }

  useEffect(() => {
    montadoRef.current = true // StrictMode desmonta y vuelve a montar
    return () => { montadoRef.current = false; detenerTemporizador() }
  }, [])

  // Al cambiar el correo, lo verificado y la espera son de la cuenta anterior.
  useEffect(() => {
    generacionRef.current += 1
    enfriamiento.current = crearEnfriamientoReenvio()
    detenerTemporizador()
    setSegundosReenvio(0) // eslint-disable-line react-hooks/set-state-in-effect -- reset al cambiar el correo
    setVerificado(false)
    setAviso('') // el aviso nombra el correo anterior
  }, [correo])

  // Al volver a escribir el código, el error previo deja de estar pegado al campo.
  useEffect(() => {
    if (codigoVerif) setError('') // eslint-disable-line react-hooks/set-state-in-effect -- limpiar el error al teclear
  }, [codigoVerif])

  const verificar = async (e: FormEvent) => {
    e.preventDefault()
    if (verificandoRef.current) return
    setError('')
    if (!codigoVerif.trim()) { setError('Ingresá el código de verificación'); return }
    verificandoRef.current = true
    setLoading(true)
    const generacion = generacionRef.current
    try {
      await authService.verificarCorreoNegocio(correo, codigoVerif.trim())
      if (generacion !== generacionRef.current) return
      setCorreoVerificado(true)
      setVerificado(true)
      toast({ message: '¡Correo verificado!', type: 'success' })
    } catch (err: unknown) {
      if (generacion !== generacionRef.current) return
      setError(mensajeErrorAuth(err, 'Código incorrecto o expirado') || 'Código incorrecto o expirado')
    } finally {
      verificandoRef.current = false
      setLoading(false)
    }
  }

  const reenviar = async () => {
    if (reenviandoRef.current) return
    const faltan = enfriamiento.current.faltan()
    if (faltan > 0) {
      toast({ message: `Esperá ${faltan} s para pedir otro código`, type: 'info' })
      return
    }
    reenviandoRef.current = true
    setReenvioLoad(true); setError(''); setAviso('')
    const generacion = generacionRef.current
    try {
      await authService.reenviarCodigoNegocio()
      if (generacion !== generacionRef.current) return
      setOtpFalló(false)
      setCodigoVerif('')
      enfriamiento.current.iniciar()
      arrancarTemporizador()
      setAviso(i18n.t('comprador.app.codigoNuevoEnviado', { correo }))
      toast({ message: `Código reenviado a ${correo}`, type: 'success' })
    } catch (err: unknown) {
      if (generacion !== generacionRef.current) return
      const msg = mensajeErrorAuth(err, 'Error al reenviar el código') || 'Error al reenviar el código'
      setError(msg)
      toast({ message: msg, type: 'error' })
    } finally {
      reenviandoRef.current = false
      setReenvioLoad(false)
    }
  }

  return {
    loading, reenvioLoad, otpFalló, error, aviso, codigoVerif, verificado, segundosReenvio,
    setCodigoVerif, setOtpFalló, verificar, reenviar,
  }
}
