import { useState, useRef, useEffect, type ChangeEvent, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { authService } from '@/services/authService'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import useCartStore from '@/store/cartStore'
import { abandonedCartService } from '@/services/abandonedCartService'
import { mensajeErrorAuth } from './authHelpers'
import { mensajeFaltaContrasena } from '@/utils/politicaContrasena'
import { COOLDOWN_REENVIO_SEG } from './reenvioVerificacion'
import type { AuthResponse } from '@/types/auth'
import type { CarritoRecuperable } from './CartModal'
import { carritoDeSesion } from './carritoDeSesion'
import type { TurnstileInstance } from '@marsidev/react-turnstile'

export type RegistroCompradorForm = {
  nombre: string
  apellidoPaterno: string
  apellidoMaterno: string
  correo: string
  telefono: string
  identificacion: string
  contrasenaHash: string
}

const TURNSTILE_SITE_KEY = import.meta.env.VITE_TURNSTILE_SITE_KEY

function authDataDesdeVerify(data: unknown): AuthResponse | undefined {
  if (!data || typeof data !== 'object') return undefined
  return (data as { data?: AuthResponse }).data
}


/**
 * Estado y handlers del registro (código, verificación, reenvío).
 * Orden de authService y side effects idéntico al RegisterPage original.
 */
export function useRegisterFlow() {
  const navigate   = useNavigate()
  const toast      = useToast()
  const { t }      = useTranslation()
  const loginStore = useAuthStore((s) => s.login)

  const [modo,              setModo]              = useState('comprador') // 'comprador' | 'emprendedor'
  const [step,              setStep]              = useState('form')
  const [loading,           setLoading]           = useState(false)
  const [error,             setError]             = useState('')
  const [showCartRecovery,  setShowCartRecovery]  = useState(false)
  const [recoveryCart,      setRecoveryCart]      = useState<CarritoRecuperable | null>(null)
  const addItem             = useCartStore((s) => s.addItem)
  const [correoRegistro,    setCorreoRegistro]    = useState('')
  const [codigo,            setCodigo]            = useState('')
  const [turnstileToken,    setTurnstileToken]    = useState('')
  const turnstileRef        = useRef<TurnstileInstance | null>(null)
  const reenviandoRef       = useRef(false)
  const [form, setForm] = useState<RegistroCompradorForm>({
    nombre: '', apellidoPaterno: '', apellidoMaterno: '',
    correo: '', telefono: '', identificacion: '', contrasenaHash: '',
  })

  const actualizarCampo = (field: keyof RegistroCompradorForm) => (e: ChangeEvent<HTMLInputElement>) => setForm((prev) => ({ ...prev, [field]: e.target.value }))

  /** Datos limpios del primer envío: sin espacios de sobra y correo en minúsculas (se reenvían tal cual). */
  const datosLimpios = () => ({
    ...form,
    nombre:          form.nombre.trim(),
    apellidoPaterno: form.apellidoPaterno.trim(),
    apellidoMaterno: form.apellidoMaterno.trim(),
    correo:          form.correo.trim().toLowerCase(),
    telefono:        form.telefono.trim(),
    identificacion:  form.identificacion.trim(),
  })

  /** QA4-004: espera entre reenvíos; el temporizador se limpia al desmontar. */
  const [cooldownReenvio, setCooldownReenvio] = useState(0)
  const cooldownActivo = cooldownReenvio > 0
  useEffect(() => {
    if (!cooldownActivo) return
    const id = setInterval(() => setCooldownReenvio((s) => Math.max(0, s - 1)), 1000)
    return () => clearInterval(id)
  }, [cooldownActivo])

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const faltaClave = mensajeFaltaContrasena(form.contrasenaHash, t)
    if (faltaClave) { setError(faltaClave); return }
    setError(''); setLoading(true)
    try {
      const datos = datosLimpios()
      authService.registrarConsentimiento('REGISTRO')
      authService.registrarConsentimiento('MAYORIA_EDAD')
      await authService.sendVerification({
        ...datos,
        declaraMayoriaEdad: true,
      }, turnstileToken)
      setCorreoRegistro(datos.correo)
      setStep('verify')
      setCooldownReenvio(COOLDOWN_REENVIO_SEG)
    } catch (err: unknown) {
      setError(mensajeErrorAuth(err, 'Error al enviar el código. Intentá de nuevo.') || 'Error al enviar el código. Intentá de nuevo.')
      turnstileRef.current?.reset()
    } finally {
      setTurnstileToken('')
      setLoading(false)
    }
  }

  const handleVerify = async (e: FormEvent) => {
    e.preventDefault()
    if (codigo.trim().length !== 6) { setError('El código tiene 6 dígitos'); return }
    setError(''); setLoading(true)
    try {
      const res      = await authService.verifyRegistration(correoRegistro, codigo.trim())
      const authData = authDataDesdeVerify(res.data)
      if (authData?.accessToken) {
        loginStore(authData)
        toast({ message: '¡Bienvenido a HotClick! Tu cuenta fue verificada.', type: 'success' })
        try {
          const { data: r } = await abandonedCartService.getAbandonedCartBySession()
          const cart = carritoDeSesion(r)
          if (cart) { setRecoveryCart(cart); setShowCartRecovery(true); return }
        } catch { /* sin carrito */ }
        navigate('/')
      } else { navigate('/login') }
    } catch (err: unknown) {
      setError(mensajeErrorAuth(err, 'Código incorrecto o expirado') || 'Código incorrecto o expirado')
    } finally { setLoading(false) }
  }

  const handleReenviar = async () => {
    // Dos toques rápidos no mandan dos códigos: sin comprobante nuevo no hay reenvío.
    // `reenviandoRef` es síncrono: `loading` solo cambia al re-renderizar y dos toques
    // en el mismo frame se escaparían de esa comprobación.
    if (reenviandoRef.current || loading || cooldownReenvio > 0) return
    if (TURNSTILE_SITE_KEY && !turnstileToken) return
    reenviandoRef.current = true
    setError(''); setLoading(true)
    try {
      await authService.sendVerification({
        ...datosLimpios(),
        declaraMayoriaEdad: true,
      }, turnstileToken)
      toast({ message: t('register.resentSuccess'), type: 'success' })
      setCodigo('')
      setCooldownReenvio(COOLDOWN_REENVIO_SEG)
    } catch (err: unknown) {
      setError(mensajeErrorAuth(err, 'Error al reenviar el código. Intentá de nuevo.') || 'Error al reenviar el código. Intentá de nuevo.')
    }
    finally {
      turnstileRef.current?.reset()
      setTurnstileToken('')
      setLoading(false)
      reenviandoRef.current = false
    }
  }

  return {
    t, navigate,
    modo, setModo, step, setStep, loading, error, setError,
    showCartRecovery, setShowCartRecovery, recoveryCart, addItem,
    correoRegistro, codigo, setCodigo, form, setForm,
    turnstileToken, setTurnstileToken, turnstileRef, turnstileSiteKey: TURNSTILE_SITE_KEY,
    cooldownReenvio,
    actualizarCampo, handleSubmit, handleVerify, handleReenviar,
  }
}
