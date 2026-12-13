import { useEffect, useRef, useState } from 'react'
import { useAuth, useUser } from '@clerk/react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import { useToast } from '@/components/ui/Toast'
import { authService } from '@/services/authService'
import { leoDeclaraMayoriaEdad } from '@/utils/mayoriaEdad'
import type { AuthResponse } from '@/types/auth'
import { saludoLogin } from './auth/authHelpers'
import { obtenerTokenSesion } from './sso/tokenSesionClerk'
import { guardarAvisoErrorSso } from './sso/avisoErrorSso'
import { sincronizarClerk, type SsoClerkPayload, type SsoClerkResultado } from './sso/ssoClerkSync'

/**
 * After Clerk completes the OAuth flow, this page:
 *   1. Gets the Clerk session token.
 *   2. POSTs to /api/auth/clerk-sync with the token + profile (identity comes only from the verified token).
 *   3. Stores the returned app JWT in authStore (same as email/password login).
 *   4. Signs out of Clerk (our app manages its own JWT session).
 *   5. Redirects to the app.
 * Primera cuenta social: si el API pide mayoría de edad, no cierra Clerk; muestra el checkbox.
 */
export default function SSOComplete() {
  const { isLoaded, isSignedIn, getToken, signOut } = useAuth()
  const { user }    = useUser()
  const navigate    = useNavigate()
  const login       = useAuthStore((s) => s.login)
  const toast       = useToast()
  const { t }       = useTranslation()
  const attempted   = useRef(false)
  const [fase, setFase] = useState<'conectando' | 'edad'>('conectando')
  const [declara, setDeclara] = useState(false)
  const [error, setError] = useState('')
  const [pendiente, setPendiente] = useState<{ token: string; payload: SsoClerkPayload; email: string } | null>(null)

  // H-112: signOut() sin destino hace que Clerk recargue en «/» y pisa el navigate(). Se le pasa el destino real.
  const terminarOk = async (data: AuthResponse) => {
    login(data)
    const isNewUser = !data.empresaId && data.rol === 'USUARIO_FINAL'
    const destino = isNewUser ? '/registrar-negocio' : '/'
    try { await signOut({ redirectUrl: destino }) } catch { /* ignore */ }
    toast({ message: saludoLogin(data.rol, data.nombre, t), type: 'success' })
    navigate(destino, { replace: true })
  }

  const mensajeFallo = (r: Extract<SsoClerkResultado, { ok: false; requiereEdad: false }>) => {
    if (r.codigo === 'vinculo-conflicto') return t('login.googleVinculado')
    if (r.codigo === 'correo-no-verificado') return t('login.googleCorreoNoVerificado')
    if (r.codigo === 'cuenta-protegida') return t('login.googleCuentaProtegida')
    return r.message
  }

  // H-112: el toast se pierde en la recarga que hace Clerk al cerrar sesión; el motivo queda guardado y /login lo muestra.
  const fallar = async (msg: string) => {
    guardarAvisoErrorSso(msg)
    try { await signOut({ redirectUrl: '/login' }) } catch { /* ignore */ }
    toast({ message: msg, type: 'error' })
    navigate('/login', { replace: true })
  }

  useEffect(() => {
    if (!isLoaded) return
    if (!isSignedIn || !user) {
      navigate('/login', { replace: true })
      return
    }
    if (attempted.current) return
    attempted.current = true

    void (async () => {
      try {
        const clerkToken = await obtenerTokenSesion(getToken)

        const email    = user.primaryEmailAddress?.emailAddress ?? ''
        const payload: SsoClerkPayload = {
          nombre: user.firstName ?? '',
          apellido: user.lastName ?? '',
          fotoUrl: user.imageUrl ?? '',
        }

        const yaDeclaro = leoDeclaraMayoriaEdad()
        const resultado = await sincronizarClerk(clerkToken, payload, yaDeclaro)
        if (resultado.ok) {
          await terminarOk(resultado.data)
          return
        }
        if (resultado.requiereEdad) {
          setPendiente({ token: clerkToken, payload, email })
          setFase('edad')
          return
        }
        await fallar(mensajeFallo(resultado))
      } catch (err: unknown) {
        const msg = err instanceof Error ? err.message : t('login.googleError')
        await fallar(msg)
      }
    })()
  }, [isLoaded, isSignedIn, user]) // eslint-disable-line react-hooks/exhaustive-deps

  const confirmarEdad = async () => {
    if (!pendiente || !declara) return
    setError('')
    authService.registrarConsentimiento('MAYORIA_EDAD')
    const resultado = await sincronizarClerk(pendiente.token, pendiente.payload, true)
    if (resultado.ok) {
      await terminarOk(resultado.data)
      return
    }
    if (resultado.requiereEdad) {
      setError('Debe declarar que es mayor de 18 años.')
      return
    }
    await fallar(mensajeFallo(resultado))
  }

  if (fase === 'edad') {
    return (
      <div
        style={{
          minHeight: '100vh',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          gap: 16,
          background: 'var(--hc-bg)',
          padding: 24,
        }}
      >
        <p style={{ color: 'var(--hc-text)', fontSize: 16, fontWeight: 700, textAlign: 'center', maxWidth: 360 }}>
          HotClick solo admite personas mayores de 18 años.
        </p>
        <label
          className="flex items-start gap-2.5 cursor-pointer rounded-xl p-3"
          style={{
            maxWidth: 360,
            border: `1px solid ${declara ? 'var(--hc-accent)' : 'var(--hc-border)'}`,
            background: declara ? 'color-mix(in srgb, var(--hc-accent) 5%, transparent)' : 'var(--hc-surface)',
          }}
        >
          <input
            type="checkbox"
            checked={declara}
            onChange={(e) => setDeclara(e.target.checked)}
            className="mt-0.5 shrink-0"
            style={{ accentColor: 'var(--hc-accent)', width: 15, height: 15 }}
          />
          <span className="text-xs leading-relaxed" style={{ color: 'var(--hc-muted)' }}>
            Declaro que soy mayor de 18 años. HotClick no permite cuentas de personas menores de edad.
          </span>
        </label>
        {error && <p style={{ color: 'var(--hc-danger)', fontSize: 12 }}>{error}</p>}
        <button
          type="button"
          disabled={!declara}
          onClick={() => { void confirmarEdad() }}
          className="h-11 px-6 rounded-xl font-bold text-sm text-white disabled:opacity-60"
          style={{ background: 'var(--hc-accent)' }}
        >
          Continuar
        </button>
      </div>
    )
  }

  return (
    <div role="status" aria-live="polite" className="flex min-h-screen flex-col items-center justify-center gap-3 bg-hc-n-0 px-6 text-center leading-[normal]">
      <span className="flex size-[72px] items-center justify-center rounded-full bg-hc-blue-50">
        <span aria-hidden="true" className="size-9 animate-spin rounded-full border-[3px] border-hc-blue-100 border-t-hc-blue-600" />
      </span>
      <p className="font-display text-[19px] font-bold text-hc-n-900">Conectando tu cuenta…</p>
    </div>
  )
}
