import { useState } from 'react'
import { Link } from 'react-router-dom'
import { motion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { Turnstile } from '@marsidev/react-turnstile'
import Input from '@/components/ui/Input'
import PhoneField from '@/components/ui/PhoneField'
import { MIN_PASSWORD, STEP_MOTION } from './registroEmpresaHelpers'
import TextoFlecha from '@/components/ui/TextoFlecha'
import { IconoOjo, IconoOjoTachado } from '../auth/recuperar/iconosRecuperar'
import { mensajeFaltaContrasena, MENSAJE_POLITICA_CONTRASENA } from '@/utils/politicaContrasena'
import type { ChangeEvent, FormEvent, RefObject } from 'react'
import type { TurnstileInstance } from '@marsidev/react-turnstile'
import type { RegistroEmpresaForm } from './registroEmpresaHelpers'
import { guardarDeclaraMayoriaEdad } from '@/utils/mayoriaEdad'

const TURNSTILE_SITE_KEY = import.meta.env.VITE_TURNSTILE_SITE_KEY as string | undefined

export default function StepDatosAdmin({
  form, error, loading, aceptaTerminos, declaraMayoriaEdad, turnstileRef,
  turnstileError, resetTurnstile,
  onCampo, onTelefono, onAceptaChange, onDeclaraMayoriaEdad, onTurnstileToken, onSubmit, onAtras,
}: {
  form: RegistroEmpresaForm
  error: string
  loading: boolean
  aceptaTerminos: boolean
  declaraMayoriaEdad: boolean
  turnstileRef: RefObject<TurnstileInstance | null>
  turnstileError: boolean
  resetTurnstile: () => void
  onCampo: (campo: keyof RegistroEmpresaForm) => (evento: ChangeEvent<HTMLInputElement>) => void
  onTelefono: (val: string) => void
  onAceptaChange: (acepta: boolean) => void
  onDeclaraMayoriaEdad: (declara: boolean) => void
  onTurnstileToken: (token: string) => void
  onSubmit: (e: FormEvent) => void
  onAtras: () => void
}) {
  const { t } = useTranslation()
  const [verPassword, setVerPassword] = useState(false)
  const reglasPassword = mensajeFaltaContrasena(form.passwordAdmin, t) ?? MENSAJE_POLITICA_CONTRASENA

  return (
    <motion.form key="s2" {...STEP_MOTION} onSubmit={onSubmit} noValidate className="space-y-4">
      <div className="flex items-center gap-2 px-3 py-2.5 rounded-xl mb-2"
        style={{ background: 'var(--hc-surface-2)', border: '1px solid var(--hc-border)' }}>
        <span style={{ fontSize: '0.75rem', color: 'var(--hc-muted)' }}>
          Negocio: <strong style={{ color: 'var(--hc-text)' }}>{form.nombreEmpresa}</strong>
        </span>
      </div>
      <Input label={t('fijos.registro.nombreCompletoReq')} placeholder="Ana García" autoComplete="given-name"
        value={form.nombreAdmin} onChange={onCampo('nombreAdmin')} required maxLength={100} />
      <Input label="Tu correo *" type="email" placeholder="ana@miempresa.com" autoComplete="email"
        value={form.correoAdmin} onChange={onCampo('correoAdmin')} required maxLength={150} />
      <div className="flex items-end gap-2">
        <Input containerClassName="flex-1" label={t('fijos.registro.contrasenaReq')} type={verPassword ? 'text' : 'password'}
          placeholder={`Mínimo ${MIN_PASSWORD} caracteres`} autoComplete="new-password"
          aria-describedby="registro-admin-clave-reglas"
          value={form.passwordAdmin} onChange={onCampo('passwordAdmin')} required minLength={MIN_PASSWORD} maxLength={128} />
        <button type="button" onClick={() => setVerPassword((v) => !v)}
          aria-label={verPassword
            ? t('register.negocio.ocultarContrasena', 'Ocultar contraseña')
            : t('register.negocio.mostrarContrasena', 'Mostrar contraseña')}
          aria-pressed={verPassword}
          className="flex shrink-0 items-center justify-center rounded-[10px] min-h-[44px] min-w-[44px]"
          style={{
            width: 44, height: 44, border: '1px solid var(--hc-border)',
            background: 'var(--hc-surface-2)', color: 'var(--hc-text)', cursor: 'pointer',
          }}>
          {verPassword ? <IconoOjoTachado /> : <IconoOjo />}
        </button>
      </div>
      <p id="registro-admin-clave-reglas" className="text-xs leading-relaxed px-1" style={{ color: 'var(--hc-muted)' }}>
        {reglasPassword}
      </p>
      <PhoneField label={t('fijos.registro.telefonoPersonalOpcional')} autoComplete="tel"
        value={form.telefonoAdmin} onChange={onTelefono} />

      <label style={{
        display: 'flex', alignItems: 'flex-start', gap: 10, cursor: 'pointer', padding: '0.75rem',
        borderRadius: 10,
        border: `1px solid ${aceptaTerminos ? 'var(--hc-accent)' : 'var(--hc-border)'}`,
        background: aceptaTerminos ? 'color-mix(in srgb, var(--hc-accent) 5%, transparent)' : 'var(--hc-surface-2)',
        transition: 'all 0.15s',
      }}>
        <input
          type="checkbox"
          checked={aceptaTerminos}
          onChange={(e) => onAceptaChange(e.target.checked)}
          style={{ marginTop: 2, flexShrink: 0, accentColor: 'var(--hc-accent)', width: 16, height: 16, cursor: 'pointer' }}
        />
        <span style={{ fontSize: 12, color: 'var(--hc-muted)', lineHeight: 1.6 }}>
          {t('register.negocio.consentPrefijo')}{' '}
          <Link to="/privacidad" style={{ color: 'var(--hc-accent)', textDecoration: 'underline' }} target="_blank" rel="noopener noreferrer">{t('register.privacyLink')}</Link>{' '}
          {t('register.negocio.consentY')}{' '}
          <Link to="/terminos" style={{ color: 'var(--hc-accent)', textDecoration: 'underline' }} target="_blank" rel="noopener noreferrer">{t('register.termsLink')}</Link>{' '}
          {t('register.negocio.consentSufijo')} <a href="mailto:hotclick.cr@gmail.com" style={{ color: 'var(--hc-accent)' }}>hotclick.cr@gmail.com</a>. {t('register.negocio.consentSufijoPlazo')}
        </span>
      </label>

      <label style={{
        display: 'flex', alignItems: 'flex-start', gap: 10, cursor: 'pointer', padding: '0.75rem',
        borderRadius: 10,
        border: `1px solid ${declaraMayoriaEdad ? 'var(--hc-accent)' : 'var(--hc-border)'}`,
        background: declaraMayoriaEdad ? 'color-mix(in srgb, var(--hc-accent) 5%, transparent)' : 'var(--hc-surface-2)',
        transition: 'all 0.15s',
      }}>
        <input
          type="checkbox"
          checked={declaraMayoriaEdad}
          onChange={(e) => {
            onDeclaraMayoriaEdad(e.target.checked)
            guardarDeclaraMayoriaEdad(e.target.checked)
          }}
          style={{ marginTop: 2, flexShrink: 0, accentColor: 'var(--hc-accent)', width: 16, height: 16, cursor: 'pointer' }}
        />
        <span style={{ fontSize: 12, color: 'var(--hc-muted)', lineHeight: 1.6 }}>
          Declaro que soy mayor de 18 años. HotClick no permite cuentas de personas menores de edad.
        </span>
      </label>

      {TURNSTILE_SITE_KEY && (
        <Turnstile
          ref={turnstileRef}
          siteKey={TURNSTILE_SITE_KEY}
          onSuccess={onTurnstileToken}
          onError={() => onTurnstileToken('')}
          onExpire={() => onTurnstileToken('')}
          options={{ appearance: 'invisible' as 'always' }}
        />
      )}

      <div className="space-y-2">
        <div className="flex gap-2.5">
          <button type="button" onClick={onAtras} className="hc-btn hc-btn-outline px-4">
            <TextoFlecha dir="atras">Atrás</TextoFlecha>
          </button>
          <button type="submit" disabled={loading}
            className="hc-btn hc-btn-primary hc-btn-lg flex-1 disabled:opacity-60"
            style={{ background: 'var(--hc-primary-boton)', borderColor: 'var(--hc-primary-boton)', boxShadow: '0 4px 20px rgba(231,59,51,0.3)' }}>
            {loading
              ? (
                <span className="flex items-center gap-2">
                  <svg className="w-4 h-4 animate-spin" fill="none" viewBox="0 0 24 24">
                    <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="3" />
                    <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
                  </svg>
                  Creando…
                </span>
              )
              : '¡Crear mi empresa!'}
          </button>
        </div>
        {error && (
          <div role="alert" className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 rounded-xl text-xs"
            style={{ background: 'color-mix(in srgb, var(--hc-danger) 7%, transparent)', border: '1px solid color-mix(in srgb, var(--hc-danger) 22%, transparent)', color: 'var(--hc-danger)' }}>
            <span>{error}</span>
            {turnstileError && (
              <button type="button" onClick={resetTurnstile}
                className="hc-btn hc-btn-outline px-3 min-h-[44px]"
                style={{ minHeight: 44 }}>
                {t('register.negocio.reintentar', 'Reintentar')}
              </button>
            )}
          </div>
        )}
      </div>
    </motion.form>
  )
}
