import '@/utils/limpiarUrlInvitacion'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import './i18n'
import App from './App'
import { registerSW } from 'virtual:pwa-register'
import { iniciarMovimiento } from '@/utils/movimiento'
import { initSentry, syncSentryUser } from '@/utils/sentryDiferido'
import useAuthStore from '@/store/authStore'
import { instalarDepuracionMetaSeo } from '@/components/seo/metaInicialesSeo'
import { crearLimitadorChequeo, debeAutoActualizar, debeMostrarAvisoSw, marcarActualizacionEnEspera, registrarAplicarSwUpdate, trasCargaInactiva } from '@/app/swUpdate'

initSentry()
const sesion = useAuthStore.getState()
if (sesion.userId) {
  syncSentryUser({ userId: sesion.userId, empresaId: sesion.empresaId, rol: sesion.userRole })
}

// Se registra después de la primera carga (load + inactividad), así el precache no compite con lo que ve el usuario (F4-006).
function registrarServiceWorker() {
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

if ('serviceWorker' in navigator) trasCargaInactiva(registrarServiceWorker)

// PostHog se carga aparte, solo con consentimiento de analítica (utils/posthog.ts → cargarPosthog).
const AppRoot = <App />

const raiz = document.getElementById('root')
if (!raiz) {
  throw new Error('No se encontró #root')
}

// Antes de montar React: las metas SEO del HTML servido quedan como valor por defecto y se quitan cuando la página pinta las suyas.
instalarDepuracionMetaSeo()

iniciarMovimiento()

createRoot(raiz).render(
  <StrictMode>{AppRoot}</StrictMode>,
)
