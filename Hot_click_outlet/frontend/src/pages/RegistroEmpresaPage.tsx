import { useRef, useState, type ChangeEvent, type CSSProperties, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { HotClickMark } from '@/components/ui/BrandLogo'
import { AnimatePresence } from 'framer-motion'
import { authService } from '@/services/authService'
import { useToast } from '@/components/ui/Toast'
import useAuthStore from '@/store/authStore'
import Seo from '@/components/seo/Seo'
import {
  authDataRegistroEmpresa,
  type RegistroEmpresaForm,
  telefonoOpcional,
  errorRegistroLegible,
  faltantesPasoAdmin,
} from './registro-empresa/registroEmpresaHelpers'
import RegistroEmpresaAside from './registro-empresa/RegistroEmpresaAside'
import StepDatosEmpresa from './registro-empresa/StepDatosEmpresa'
import StepDatosAdmin from './registro-empresa/StepDatosAdmin'
import { useSesionViva } from '@/app/useSesionViva'
import { PageLoader } from '@/components/ui/Spinner'
import { rutaLoginConRetorno } from '@/utils/authRedirect'
import { destinoVender, RUTA_PANEL_VENDEDOR, RUTA_REGISTRO_EMPRESA, RUTA_REGISTRAR_NEGOCIO } from '@/utils/destinoVender'
import { mensajeErrorAuth } from './auth/authHelpers'
import { exigeDeclaracion } from '@/utils/fiscal'
import { MENSAJE_POLITICA_CONTRASENA } from '@/utils/politicaContrasena'
import type { TurnstileInstance } from '@marsidev/react-turnstile'
import EmprendeCupoBanner from './emprende/EmprendeCupoBanner'
import { leerPlanQuery, esPlanPago, planIdToNombreBackend } from './registro-empresa/planQueryParam'
import { useUbicacionDespachoForm } from '@/hooks/useUbicacionDespachoForm'
import {
  MENSAJE_UBICACION_INCOMPLETA,
  payloadUbicacionRegistro,
  ubicacionIniciada,
} from '@/prototipo/compartido/ubicacionDespachoHelpers'

const TURNSTILE_SITE_KEY = import.meta.env.VITE_TURNSTILE_SITE_KEY as string | undefined
const FALLBACK_TURNSTILE = 'No pudimos comprobar que sos una persona'

const STEP_TITLES = ['Tu empresa', 'Tu cuenta de acceso']
const STEP_DESCS = [
  'Nombre del negocio y tu situación ante Hacienda; el resto lo completás después.',
  'Con estos datos iniciás sesión en el panel.',
]
const STEP_LABELS = ['Tu empresa', 'Tu cuenta']

function estiloPaso(indice: number, step: number): CSSProperties {
  if (indice < step) {
    return { background: 'var(--hc-success, #22c55e)', color: '#fff' }
  }
  if (indice === step) {
    return { background: 'var(--hc-primary-boton)', color: '#fff', boxShadow: '0 0 12px rgba(231,59,51,0.4)' }
  }
  return { background: 'var(--hc-surface-2)', border: '1px solid var(--hc-border)', color: 'var(--hc-muted)' }
}

function BarraProgreso({ step }: { step: number }) {
  return (
    <div className="flex items-center gap-3 mb-6">
      {STEP_LABELS.map((label, i) => (
        <div key={label} className="flex items-center gap-2">
          <div className="w-6 h-6 rounded-full flex items-center justify-center text-xs font-bold transition-all duration-300"
            style={estiloPaso(i, step)}>
            {i < step
              ? <svg className="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24" strokeWidth={3}><polyline points="20 6 9 17 4 12" /></svg>
              : i + 1}
          </div>
          <span className="text-xs font-medium" style={{ color: i === step ? 'var(--hc-text)' : 'var(--hc-muted)' }}>{label}</span>
          {i < 1 && <div className="h-px w-6 mx-1 rounded transition-all duration-500" style={{ background: step > i ? 'var(--hc-primary)' : 'var(--hc-border)' }} />}
        </div>
      ))}
    </div>
  )
}

export default function RegistroEmpresaPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const { t } = useTranslation()
  const [searchParams] = useSearchParams()
  const planQuery = leerPlanQuery(searchParams.toString())
  const planPago = esPlanPago(planQuery)
  const loginStore = useAuthStore((s) => s.login)
  const sesion = useSesionViva()
  const userRole = useAuthStore((s) => s.userRole)
  const empresaId = useAuthStore((s) => s.empresaId)

  const [step, setStep] = useState(0)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [aceptaTerminos, setAceptaTerminos] = useState(false)
  const [declaraMayoriaEdad, setDeclaraMayoriaEdad] = useState(false)
  const [turnstileToken, setTurnstileToken] = useState('')
  const [turnstileError, setTurnstileError] = useState(false)
  const turnstileRef = useRef<TurnstileInstance | null>(null)
  const [form, setForm] = useState<RegistroEmpresaForm>({
    nombreEmpresa: '', correoEmpresa: '', telefonoEmpresa: '',
    nombreAdmin: '', correoAdmin: '', passwordAdmin: '', telefonoAdmin: '',
    situacionFiscal: '',
    aceptaDeclaracionFiscal: false,
  })
  const ubicacion = useUbicacionDespachoForm()

  const destino = destinoVender({ tokenVivo: sesion === 'viva', rol: userRole, empresaId })
  if (sesion === 'renovando') return <PageLoader />
  if (destino !== RUTA_REGISTRO_EMPRESA) {
    return <Navigate to={destino} replace />
  }

  const actualizarCampo = (campo: keyof RegistroEmpresaForm) => (evento: ChangeEvent<HTMLInputElement>) => setForm((prev) => ({ ...prev, [campo]: evento.target.value }))

  const handleNext = (e: FormEvent) => {
    e.preventDefault()
    setError('')
    if (!form.nombreEmpresa.trim()) {
      setError('El nombre del negocio es requerido')
      return
    }
    if (!form.situacionFiscal) {
      setError('Contanos si estás inscrito en Hacienda')
      return
    }
    if (exigeDeclaracion(form.situacionFiscal) && !form.aceptaDeclaracionFiscal) {
      setError('Aceptá la declaración para continuar')
      return
    }
    // Registro corto: la ubicación es opcional acá; si empezó a llenarla, tiene que quedar completa.
    if (ubicacionIniciada(ubicacion.ubicacion) && !ubicacion.validar()) {
      setError(MENSAJE_UBICACION_INCOMPLETA)
      return
    }
    setStep(1)
  }

  const resetTurnstile = () => {
    turnstileRef.current?.reset()
    setTurnstileToken('')
  }

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError('')
    setTurnstileError(false)
    const faltan = faltantesPasoAdmin({
      form,
      aceptaTerminos,
      declaraMayoriaEdad,
      turnstileObligatorio: Boolean(TURNSTILE_SITE_KEY),
      turnstileToken,
    })
    if (faltan.length > 0) {
      if (faltan.includes('terminos') || faltan.includes('mayoriaEdad')) {
        if (faltan.includes('terminos') && faltan.includes('mayoriaEdad')) {
          setError(t('register.negocio.errTerminosYMayoriaEdad'))
        } else if (faltan.includes('terminos')) {
          setError(t('register.negocio.errTerminos'))
        } else {
          setError(t('register.negocio.errMayoriaEdad'))
        }
        return
      }
      if (faltan.includes('nombre')) {
        setError(t('register.negocio.errNombreRequerido'))
        return
      }
      if (faltan.includes('correo')) {
        setError(t('register.negocio.errCorreoRequerido'))
        return
      }
      if (faltan.includes('contrasena')) {
        setError(MENSAJE_POLITICA_CONTRASENA)
        return
      }
      if (faltan.includes('turnstile')) {
        setTurnstileError(true)
        setError(t('register.negocio.turnstileFallo', FALLBACK_TURNSTILE))
        return
      }
    }
    setLoading(true)
    authService.registrarConsentimiento('REGISTRO')
    authService.registrarConsentimiento('MAYORIA_EDAD')
    try {
      const { data } = await authService.registroEmpresa({
        nombreEmpresa:        form.nombreEmpresa.trim(),
        correoEmpresa:        form.correoEmpresa.trim().toLowerCase() || undefined,
        telefonoEmpresa:      telefonoOpcional(form.telefonoEmpresa),
        nombreAdmin:          form.nombreAdmin.trim() || undefined,
        correoAdmin:          form.correoAdmin.trim().toLowerCase(),
        passwordAdmin:        form.passwordAdmin,
        telefonoAdmin:        telefonoOpcional(form.telefonoAdmin),
        situacionFiscal:      form.situacionFiscal,
        ...(exigeDeclaracion(form.situacionFiscal) ? { aceptaDeclaracionFiscal: form.aceptaDeclaracionFiscal } : {}),
        ...(ubicacionIniciada(ubicacion.ubicacion) ? payloadUbicacionRegistro(ubicacion.ubicacion) : {}),
        ...(planQuery ? { plan: planIdToNombreBackend(planQuery) } : {}),
        declaraMayoriaEdad: true,
        ...(turnstileToken ? { turnstileToken } : {}),
      })
      const authData = authDataRegistroEmpresa(data)
      if (authData?.accessToken) {
        loginStore(authData)
        if (planPago && planQuery) {
          navigate(`/registro-empresa/activar-plan?plan=${planQuery}`)
          return
        }
        toast({ message: '¡Negocio creado! Bienvenido a tu panel.', type: 'success' })
        navigate(RUTA_PANEL_VENDEDOR)
        return
      }
      setError('Registro incompleto. Intentá de nuevo.')
      resetTurnstile()
    } catch (err: unknown) {
      const msg = mensajeErrorAuth(err, '')
      setError(msg ? errorRegistroLegible(msg) : 'Error al registrar. Intentá de nuevo.')
      resetTurnstile()
    } finally {
      setLoading(false)
    }
  }

  return (
    <>
    <Seo
      title={t('register.negocio.seoTitulo')}
      description={t('register.negocio.seoDescripcion')}
      url="https://hotclick.lat/registro-empresa"
    />
    <div className="min-h-screen flex" style={{ fontFamily: 'var(--hc-font-text)' }}>

      <RegistroEmpresaAside />

      <main id="main-content" className="flex-1 flex flex-col overflow-y-auto" style={{ background: 'var(--hc-bg)' }}>

        <div className="flex items-center justify-between px-6 py-4 shrink-0"
          style={{ borderBottom: '1px solid var(--hc-border)' }}>
          <Link to="/" className="flex items-center gap-2.5" style={{ textDecoration: 'none' }}>
            <HotClickMark size={28} className="shrink-0" />
            <span className="hc-wordmark lg:hidden" style={{ fontSize: '1rem' }}>
              <span className="hot">Hot</span><span className="click">Click</span>
            </span>
          </Link>
          <div className="flex items-center gap-2.5">
            <span style={{ color: 'var(--hc-muted)', fontSize: '0.8rem' }}>{t('register.alreadyAccount')}</span>
            <Link
              to={rutaLoginConRetorno(RUTA_REGISTRAR_NEGOCIO)}
              className="hc-btn hc-btn-ghost hc-btn-sm"
              style={{ textDecoration: 'none' }}
            >
              Iniciar sesión
            </Link>
          </div>
        </div>

        <div className="flex-1 flex flex-col items-center px-5 py-8">

          <div className="text-center mb-8 w-full max-w-[460px]">
            <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-full text-xs font-semibold mb-4"
              style={{ background: 'rgba(231,59,51,0.04)', border: '1px solid rgba(231,59,51,0.22)', color: 'var(--hc-primary-text)', letterSpacing: '0.06em' }}>
              <span className="w-1.5 h-1.5 rounded-full bg-hc-primary animate-pulse"></span>
              <span>Registro de emprendimiento</span>
            </div>
            <h1 style={{ fontFamily: 'var(--hc-font-display)', fontWeight: 800, fontSize: 'clamp(1.9rem, 5vw, 2.8rem)', color: 'var(--hc-text)', lineHeight: 1.05, marginBottom: '0.5rem', letterSpacing: '-0.01em' }}>
              Registrá tu empresa
            </h1>
            <p style={{ color: 'var(--hc-muted)', fontSize: '0.9rem' }}>
              Cuenta nueva acá. Si ya comprás en HotClick, iniciá sesión y registrá el negocio sin crear otra cuenta.
            </p>
            {planQuery ? (
              <div className="mt-4 inline-flex items-center gap-2 px-3 py-1.5 rounded-full text-xs font-semibold"
                style={{ background: 'rgba(23,71,168,0.08)', border: '1px solid rgba(23,71,168,0.22)', color: 'var(--hc-blue-600)' }}>
                Plan elegido: {t(`emprende.plan${planQuery === 'negocio-plus' ? 'Plus' : planQuery === 'pyme' ? 'Pyme' : 'Emprendedor'}Title`)}
              </div>
            ) : null}
            <div className="mt-4 text-left">
              <EmprendeCupoBanner />
            </div>
          </div>

          <div className="w-full max-w-[460px]">

            <div style={{
              background: 'var(--hc-surface)', border: '1px solid var(--hc-border)',
              borderRadius: 20, overflow: 'hidden',
              boxShadow: '0 8px 40px var(--hc-shadow)',
            }}>
              <div style={{
                height: 3,
                background: 'linear-gradient(90deg, transparent, var(--hc-primary), transparent)',
              }} />

              <div className="p-6 sm:p-8">

                <div className="mb-6">
                  <h2 style={{ fontFamily: 'var(--hc-font-display)', fontWeight: 800, fontSize: '1.7rem', color: 'var(--hc-text)', lineHeight: 1.1, letterSpacing: '-0.01em' }}>
                    {STEP_TITLES[step]}
                  </h2>
                  <p style={{ color: 'var(--hc-muted)', fontSize: '0.85rem', marginTop: '0.3rem' }}>
                    {STEP_DESCS[step]}
                  </p>
                </div>

                <BarraProgreso step={step} />

                <AnimatePresence mode="wait">
                  {step === 0 && (
                    <StepDatosEmpresa
                      key="s0"
                      form={form}
                      ubicacion={ubicacion}
                      error={error}
                      onCampo={actualizarCampo}
                      onTelefono={(val) => setForm((p) => ({ ...p, telefonoEmpresa: val }))}
                      onSituacionFiscalChange={(v) => setForm((p) => ({ ...p, situacionFiscal: v, aceptaDeclaracionFiscal: exigeDeclaracion(v) ? p.aceptaDeclaracionFiscal : false }))}
                      onAceptaDeclaracionChange={(v) => setForm((p) => ({ ...p, aceptaDeclaracionFiscal: v }))}
                      onSubmit={handleNext}
                    />
                  )}
                  {step === 1 && (
                    <StepDatosAdmin
                      key="s1"
                      form={form}
                      error={error}
                      loading={loading}
                      aceptaTerminos={aceptaTerminos}
                      declaraMayoriaEdad={declaraMayoriaEdad}
                      turnstileRef={turnstileRef}
                      turnstileError={turnstileError}
                      resetTurnstile={resetTurnstile}
                      onCampo={actualizarCampo}
                      onTelefono={(val) => setForm((p) => ({ ...p, telefonoAdmin: val }))}
                      onAceptaChange={setAceptaTerminos}
                      onDeclaraMayoriaEdad={setDeclaraMayoriaEdad}
                      onTurnstileToken={(token) => {
                        setTurnstileToken(token)
                        if (token) {
                          setTurnstileError(false)
                          setError((prev) => (
                            prev === t('register.negocio.turnstileFallo', FALLBACK_TURNSTILE) ? '' : prev
                          ))
                        }
                      }}
                      onSubmit={handleSubmit}
                      onAtras={() => { setStep(0); setError('') }}
                    />
                  )}
                </AnimatePresence>
              </div>
            </div>

            <p className="text-center text-xs mt-6" style={{ color: 'var(--hc-muted)' }}>
              © {new Date().getFullYear()} HotClick · Costa Rica ·{' '}
              <Link to="/informacion" className="hover:underline" style={{ color: 'var(--hc-accent)' }}>{t('footer.terminosShort')}</Link>
            </p>
          </div>
        </div>
      </main>
    </div>
    </>
  )
}
