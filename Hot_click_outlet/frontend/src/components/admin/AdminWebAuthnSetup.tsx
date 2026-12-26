import { useState, useEffect } from 'react'
import useAuthStore from '@/store/authStore'
import { webAuthnService } from '@/services/webAuthnService'
import { esCancelacionWebAuthn, mensajeAmigable } from '@/utils/mensajeAmigable'

type WebAuthnMsg = { text: string; type: 'success' | 'error' }


export default function AdminWebAuthnSetup() {
  const [hasKey, setHasKey]     = useState(false)
  const [loading, setLoading]   = useState(true)
  const [working, setWorking]   = useState(false)
  const [msg, setMsg]           = useState<WebAuthnMsg | null>(null)   // { text, type: 'success'|'error' }
  const [deviceName, setDeviceName] = useState('Llave de seguridad')
  // Solo si el servidor lo pide (2FA obligatorio de ADMIN encendido): contraseña y luego el código del correo.
  const [pide, setPide]         = useState<'nada' | 'contrasena' | 'codigo'>('nada')
  const [contrasena, setContrasena] = useState('')
  const [codigoCorreo, setCodigoCorreo] = useState('')
  // Solo si la cuenta ya tiene app de autenticación: la llave también prueba la app.
  const [pideApp, setPideApp]   = useState(false)
  const [codigoApp, setCodigoApp] = useState('')
  const logout = useAuthStore((s) => s.logout)

  useEffect(() => {
    webAuthnService.hasCredentials()
      .then(v => setHasKey(v))
      .catch((err: unknown) => { console.error('[AdminWebAuthnSetup] hasCredentials', err) })
      .finally(() => setLoading(false))
  }, [])

  const handleRegister = async () => {
    setWorking(true)
    setMsg(null)
    try {
      const r = await webAuthnService.registerKey(deviceName, contrasena, codigoCorreo, codigoApp)
      if (r.estado === 'requiereCodigoCorreo') {
        setPide('codigo')
        setPideApp(r.requiereCodigoApp)
        setMsg({ text: r.requiereCodigoApp
          ? 'Te enviamos un código al correo. Escribilo junto con el código de tu app para registrar la llave.'
          : 'Te enviamos un código al correo. Escribilo para registrar la llave.', type: 'success' })
        return
      }
      setHasKey(true)
      setPide('nada'); setPideApp(false); setContrasena(''); setCodigoCorreo(''); setCodigoApp('')
      if (r.sesionesCerradas) {
        // Las sesiones abiertas antes nacieron sin este factor: el servidor las cortó, incluida esta.
        setMsg({ text: 'Llave registrada. Por seguridad cerramos las sesiones abiertas: volvé a entrar con tu contraseña y la llave.', type: 'success' })
        setTimeout(logout, 4000)
      } else {
        setMsg({ text: 'Llave registrada correctamente.', type: 'success' })
      }
    } catch (err: unknown) {
      const d = (err as { response?: { data?: { requiereContrasena?: boolean; requiereCodigoCorreo?: boolean; requiereCodigoApp?: boolean } } } | null)?.response?.data
      if (d?.requiereContrasena) setPide('contrasena')
      else if (d?.requiereCodigoCorreo) { setPide('codigo'); setCodigoCorreo('') }
      else if (d?.requiereCodigoApp) { setPide('codigo'); setPideApp(true); setCodigoApp('') }
      if (esCancelacionWebAuthn(err)) {
        // El código del correo ya se gastó al iniciar: se vacía y el próximo intento pide uno nuevo.
        setCodigoCorreo(''); setCodigoApp('')
        if (pide !== 'nada') setPide('contrasena')
        setMsg({ text: 'Registro cancelado. Si volvés a intentar te enviamos un código nuevo.', type: 'error' })
      } else {
        setMsg({ text: mensajeAmigable(err, 'No pudimos registrar la llave. Intentá de nuevo.'), type: 'error' })
      }
    } finally {
      setWorking(false)
    }
  }

  if (loading) return null

  return (
    <div className="rounded-2xl border border-neutral-200 p-6 space-y-4">
      <div className="flex items-center gap-3">
        <div className="w-10 h-10 rounded-xl bg-blue-50 flex items-center justify-center shrink-0">
          <svg className="w-5 h-5 text-blue-600" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.5}>
            <path strokeLinecap="round" strokeLinejoin="round"
              d="M15.75 5.25a3 3 0 013 3m3 0a6 6 0 01-7.029 5.912c-.563-.097-1.159.026-1.563.43L10.5 17.25H8.25v2.25H6v2.25H2.25v-2.818c0-.597.237-1.17.659-1.591l6.499-6.499c.404-.404.527-1 .43-1.563A6 6 0 1121.75 8.25z" />
          </svg>
        </div>
        <div>
          <h3 className="font-semibold text-neutral-900">Llave de seguridad (WebAuthn)</h3>
          <p className="text-sm text-neutral-500">
            {hasKey
              ? 'Tenés una llave de seguridad registrada. Al iniciar sesión se te pedirá usarla.'
              : 'Registrá una llave USB, NFC o Bluetooth para requerir autenticación física al ingresar.'}
          </p>
        </div>
      </div>

      {!hasKey && (
        <div className="space-y-3">
          <div>
            <label htmlFor="webauthn-device-name" className="text-sm font-medium text-neutral-700 block mb-1">
              Nombre del dispositivo
            </label>
            <input
              id="webauthn-device-name"
              type="text"
              value={deviceName}
              onChange={e => setDeviceName(e.target.value)}
              placeholder="Ej: YubiKey 5, Titan Key..."
              className="w-full border border-neutral-200 rounded-xl px-4 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500"
            />
          </div>

          {pide !== 'nada' && (
            <div>
              <label htmlFor="webauthn-contrasena" className="text-sm font-medium text-neutral-700 block mb-1">
                Contraseña actual
              </label>
              <input id="webauthn-contrasena" type="password" autoComplete="current-password" value={contrasena}
                onChange={e => setContrasena(e.target.value)}
                className="w-full border border-neutral-200 rounded-xl px-4 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500" />
            </div>
          )}
          {pide === 'codigo' && (
            <div>
              <label htmlFor="webauthn-codigo-correo" className="text-sm font-medium text-neutral-700 block mb-1">
                Código que te enviamos al correo
              </label>
              <input id="webauthn-codigo-correo" type="text" inputMode="numeric" autoComplete="one-time-code" maxLength={6}
                value={codigoCorreo} onChange={e => setCodigoCorreo(e.target.value.replace(/\D/g, '').slice(0, 6))}
                className="w-full border border-neutral-200 rounded-xl px-4 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500" />
            </div>
          )}
          {pide === 'codigo' && pideApp && (
            <div>
              <label htmlFor="webauthn-codigo-app" className="text-sm font-medium text-neutral-700 block mb-1">
                Código de tu app de autenticación
              </label>
              <input id="webauthn-codigo-app" type="text" inputMode="numeric" autoComplete="one-time-code" maxLength={6}
                value={codigoApp} onChange={e => setCodigoApp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                className="w-full border border-neutral-200 rounded-xl px-4 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-blue-500" />
            </div>
          )}

          <button type="button"
            onClick={handleRegister}
            disabled={working}
            className="flex items-center gap-2 px-4 py-2.5 rounded-xl bg-blue-600 text-white text-sm font-medium hover:bg-blue-700 disabled:opacity-60 transition-colors"
          >
            <svg className="w-4 h-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
            </svg>
            {working ? 'Esperando llave...' : 'Registrar llave de seguridad'}
          </button>
        </div>
      )}

      {hasKey && (
        <div className="flex items-center gap-2 text-sm text-green-700 bg-green-50 px-4 py-2.5 rounded-xl">
          <svg className="w-4 h-4 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M4.5 12.75l6 6 9-13.5" />
          </svg>
          Llave activa — requerida en cada inicio de sesión
        </div>
      )}

      {msg && (
        <p className={`text-sm px-4 py-2.5 rounded-xl ${
          msg.type === 'success'
            ? 'bg-green-50 text-green-700'
            : 'bg-red-50 text-red-700'
        }`}>
          {msg.text}
        </p>
      )}
    </div>
  )
}
