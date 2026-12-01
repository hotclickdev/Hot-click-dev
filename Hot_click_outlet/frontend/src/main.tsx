import '@/utils/limpiarUrlInvitacion'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import './i18n'
import App from './App'
import { registerSW } from 'virtual:pwa-register'
import { PostHogProvider } from '@posthog/react'
import { initSentry, syncSentryUser } from '@/utils/sentryClient'
import { sanitizarCapturaPosthog } from '@/utils/posthog'
import useAuthStore from '@/store/authStore'
import { instalarDepuracionMetaSeo } from '@/components/seo/metaInicialesSeo'
import { crearLimitadorChequeo, debeAutoActualizar, debeMostrarAvisoSw, marcarActualizacionEnEspera, registrarAplicarSwUpdate } from '@/app/swUpdate'

initSentry()
const sesion = useAuthStore.getState()
if (sesion.userId) {
  syncSentryUser({ userId: sesion.userId, empresaId: sesion.empresaId, rol: sesion.userRole })
}

const posthogOptions = {
  api_host: import.meta.env.VITE_POSTHOG_HOST,
  // $current_url, $pathname y el pageview salen sin hash ni token de invitación (aunque se pegue un enlace viejo).
  before_send: sanitizarCapturaPosthog,
  defaults: '2026-05-30' as const,
  opt_out_capturing_by_default: true,
}

if ('serviceWorker' in navigator) {
  const updateSW = registerSW({
    immediate: true,
    onNeedRefresh() {
      // Visitante sin sesión en la vitrina: la versión nueva se aplica sola (si no, se quedaba con el diseño viejo).
      // Roles, POS/caja y formularios en curso siguen con el banner "Actualizar" (ver debeAutoActualizar).
      const haySesion = Boolean(useAuthStore.getState().token || useAuthStore.getState().userId)
      if (debeAutoActualizar(globalThis.location.pathname, haySesion)) {
        void updateSW(true)
        return
      }
      // Queda en espera: si después hay un login exitoso se aplica ahí (aplicarSwTrasLogin).
      marcarActualizacionEnEspera()
      // Si el usuario dijo «Ahora no», no se vuelve a anunciar en cada recarga o foco.
      if (debeMostrarAvisoSw()) globalThis.dispatchEvent(new CustomEvent('sw-update-available'))
    },
    onOfflineReady() {},
    onRegistered(swRegistration) {
      if (swRegistration) {
        void swRegistration.update()
        setInterval(() => { void swRegistration.update() }, 60 * 60 * 1000)
        // Pestañas de larga duración (ej. caja POS abierta todo el día) no
        // esperan la hora completa: al volver a foco, chequean de una vez.
        const tocaChequear = crearLimitadorChequeo()
        document.addEventListener('visibilitychange', () => {
          if (document.visibilityState === 'visible' && tocaChequear()) void swRegistration.update()
        })
      }
    },
    onRegisterError() {},
  })
  registrarAplicarSwUpdate((recargar = true) => updateSW(recargar))
}

const AppRoot = import.meta.env.VITE_POSTHOG_PROJECT_TOKEN
  ? (
    <PostHogProvider apiKey={import.meta.env.VITE_POSTHOG_PROJECT_TOKEN} options={posthogOptions}>
      <App />
    </PostHogProvider>
  )
  : <App />

const raiz = document.getElementById('root')
if (!raiz) {
  throw new Error('No se encontró #root')
}

// Antes de montar React: las metas SEO del HTML servido quedan como valor por defecto y se quitan cuando la página pinta las suyas.
instalarDepuracionMetaSeo()

createRoot(raiz).render(
  <StrictMode>{AppRoot}</StrictMode>,
)
