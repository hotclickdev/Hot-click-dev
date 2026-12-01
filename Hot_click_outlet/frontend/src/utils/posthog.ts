import type { PostHog } from 'posthog-js'
import {
  addAdapter,
  addIdentifyAdapter,
  addResetAdapter,
  setAnalyticsConsent,
} from '@/utils/analytics'
import { getCookieConsent } from '@/utils/cookieConsent'
import { sanitizarPath, sanitizarUrl } from '@/utils/sanitizarUrl'

let adapterRegistrado = false

const PROPS_URL = ['$current_url', '$initial_current_url', '$referrer', '$initial_referrer', '$session_entry_url', '$prev_pageview_pathname']

/**
 * `before_send` de PostHog: sanitiza la URL de CADA captura (incluido el `$pageview` automático): sin hash ni token de
 * invitación de equipo. Sirve aunque alguien pegue un enlace viejo o el `replaceState` falle.
 */
export function sanitizarCapturaPosthog<T extends { properties?: Record<string, unknown> } | null>(cp: T): T {
  if (!cp?.properties) return cp
  const props = cp.properties
  for (const k of PROPS_URL) if (typeof props[k] === 'string') props[k] = sanitizarUrl(props[k] as string)
  for (const k of ['$pathname', '$pageview_pathname']) if (typeof props[k] === 'string') props[k] = sanitizarPath(props[k] as string)
  return cp
}

export const OPCIONES_POSTHOG = {
  api_host: import.meta.env.VITE_POSTHOG_HOST,
  // $current_url, $pathname y el pageview salen sin hash ni token de invitación (aunque se pegue un enlace viejo).
  before_send: sanitizarCapturaPosthog,
  defaults: '2026-05-30' as const,
  opt_out_capturing_by_default: true,
}

let cliente: Promise<PostHog> | null = null

/**
 * QA 30-nov, M4: posthog-js (~300 KB sin comprimir) ya no va en el JS inicial. Se baja e inicia solo cuando hay
 * token y el visitante aceptó analítica; sin consentimiento no se descarga. Antes lo montaba `PostHogProvider`
 * en `main.tsx` para todos, apagado hasta el opt-in.
 */
export function cargarPosthog(token: string | undefined = import.meta.env.VITE_POSTHOG_PROJECT_TOKEN): Promise<PostHog> | null {
  if (!token) return null
  cliente ??= import('posthog-js').then(({ default: ph }) => {
    ph.init(token, OPCIONES_POSTHOG)
    return ph
  })
  return cliente
}

export function initPostHog() {
  if (!import.meta.env.VITE_POSTHOG_PROJECT_TOKEN) return
  const consent = getCookieConsent()
  if (!consent?.analytics) return
  const ph = cargarPosthog()
  if (!ph) return

  void ph.then((p) => p.opt_in_capturing()).catch(() => {})
  setAnalyticsConsent(true)
  if (adapterRegistrado) return
  adapterRegistrado = true

  addAdapter((event, data) => {
    const props = { ...data }
    delete props.timestamp
    void ph.then((p) => p.capture(event, props)).catch(() => {})
  })
  addIdentifyAdapter((id, props) => {
    void ph.then((p) => p.identify(id, props)).catch(() => {})
  })
  addResetAdapter(() => {
    void ph.then((p) => p.reset()).catch(() => {})
  })
}
