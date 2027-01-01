import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Helmet } from 'react-helmet-async'
import { posponerAvisoSw } from '@/app/swUpdate'
import { claveTituloRuta } from '@/app/tituloRuta'
import { useLocation, useNavigationType } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import useCartStore from '@/store/cartStore'
import useChatStore from '@/store/chatStore'
import { escucharCarritoEntrePestanas, revisarPagoPendiente } from '@/utils/carritoPagoPendiente'
import WhatsAppFab from '@/components/ui/WhatsAppFab'
import { esRutaVisitante, whatsappOculto } from '@/components/ui/flotantes/flotantesHelpers'
import { PageLoader, PageLoaderFigma } from '@/components/ui/Spinner'
import { usePantallaSinConexion } from '@/components/ui/flotantes/pantallaSinConexionStore'
import { useAbandonedCart } from '@/hooks/useAbandonedCart'
import { useWishlistAlert } from '@/hooks/useWishlistAlert'
import { useBranding } from '@/hooks/useBranding'
import { useAvisoCargaFallida } from '@/hooks/useAvisoCargaFallida'
import { useHuboInteraccion, useModuloDiferido } from '@/hooks/useModuloDiferido'
import { initAnalytics } from '@/utils/initAnalytics'
import { identifyUser, analytics } from '@/utils/analytics'
import { trackPageView } from '@/utils/ga4'
import { captureAttributionFromLocation } from '@/utils/attribution'
import { sincronizarRastreoConConsentimiento } from '@/utils/rastreoAnalitica'
import { trackAiPage } from '@/components/ai/aiChat/aiChatBehavior'
import { chatModalVisible, surfaceFromPath } from '@/components/ai/aiChat/chatSurface'
import { esRutaTienda } from '@/utils/rutaTienda'
import { esRutaPanel } from '@/utils/rutaPanel'
import { esRutaClaudeclick, esRutaPrototipo, esRutaVendedorFigma, esRutaVisitanteFigma } from '@/utils/rutaPrototipo'
import { cambiaDePagina, destinoScroll, guardarPosicion, irAPosicion, posicionGuardada } from '@/app/restauracionScroll'

// QA 30-nov, M4: el asistente no va en el JS inicial. Baja tras la primera interacción o al abrirlo.
const importarAsistente = () => import('@/components/ai/ChatModal')
const cerrarAsistente = () => useChatStore.getState().close()

/**
 * Scroll en cada cambio de ruta: un enlace nuevo empieza arriba y «Atrás»/«Adelante» vuelve a la posición
 * que tenía esa entrada del historial (antes siempre iba al tope y el catálogo perdía el lugar al volver de la ficha).
 * También envía el pageview de GA4.
 */
export function ScrollToTop() {
  const { pathname, search, key } = useLocation()
  const tipo = useNavigationType()
  const claveActual = useRef(key)
  const urlActual = useRef<string | null>(null)
  const cancelarScroll = useRef<() => void>(() => undefined)

  // La restauración nativa llega antes de que la página tenga su alto final (datos asíncronos): la hacemos acá.
  // La posición se toma al decidir irse (clic o atrás/adelante, en captura) y no al scrollear: el router cambia de
  // página dentro de una transición y, si la página nueva es más corta, el recorte del scroll se guardaría como propio.
  useEffect(() => {
    const { history } = globalThis
    const anterior = history.scrollRestoration
    history.scrollRestoration = 'manual'
    const guardar = () => guardarPosicion(claveActual.current, globalThis.scrollY)
    globalThis.addEventListener('click', guardar, true)
    globalThis.addEventListener('popstate', guardar, true)
    return () => {
      history.scrollRestoration = anterior
      globalThis.removeEventListener('click', guardar, true)
      globalThis.removeEventListener('popstate', guardar, true)
    }
  }, [])

  useEffect(() => {
    claveActual.current = key
    const url = `${pathname}${search}`
    if (!cambiaDePagina(tipo, url, urlActual.current)) return
    urlActual.current = url
    cancelarScroll.current()
    cancelarScroll.current = irAPosicion(destinoScroll(tipo, posicionGuardada(key)))
  }, [key, tipo, pathname, search])

  useEffect(() => () => cancelarScroll.current(), [])

  useEffect(() => {
    // /r/{token}: QR de retiro. El token es un secreto de un solo uso: no va a analítica ni a tracking.
    if (pathname.startsWith('/r/') || pathname.startsWith('/repartidor/')) return
    captureAttributionFromLocation(search, pathname)
    trackPageView(pathname)
    // Paneles (la caja incluida) no son visitas al marketplace ni páginas para el asistente.
    if (esRutaPanel(pathname)) return
    analytics.visita()
    const ficha = pathname.match(/^\/productos\/([^/]+)/)
    trackAiPage(surfaceFromPath(pathname), ficha?.[1])
  }, [pathname, search])
  return null
}

/**
 * Envuelve las Routes para aplicar fade-in en cada cambio de ruta. La primera página (clave 'default' del router) se
 * pinta de una vez: con el fundido, el contenido principal tardaba más en verse (LCP, N-014).
 */
export function PageFade({ children }: { children: ReactNode }) {
  const { pathname, key } = useLocation()
  return <div key={pathname} className={key === 'default' ? undefined : 'hc-pagina-entra'}>{children}</div>
}

/**
 * WhatsApp FAB oculto en auth, admin, checkout, pago POS, prototipo y Sin conexión (`45:2264`).
 * El Home normal (`/`) no entra en esa última condición.
 */
export function ConditionalWhatsAppFab() {
  const { pathname } = useLocation()
  const pantallaSinConexion = usePantallaSinConexion()
  if (whatsappOculto(pathname, esRutaTienda(pathname), esRutaClaudeclick(pathname), pantallaSinConexion)) return null
  return <WhatsAppFab />
}

/** Asistente del marketplace: ver `chatModalVisible` (la ficha lo necesita para sus chips). */
export function ConditionalChatModal() {
  const { pathname } = useLocation()
  const visible = chatModalVisible(pathname, esRutaTienda(pathname), esRutaClaudeclick(pathname))
  const abierto = useChatStore((s) => s.isOpen)
  const interactuo = useHuboInteraccion()
  const { modulo, fallo } = useModuloDiferido(importarAsistente, visible && (interactuo || abierto))
  useAvisoCargaFallida(fallo && abierto, cerrarAsistente)
  const ChatModal = modulo?.default
  return visible && ChatModal ? <ChatModal /> : null
}

/**
 * Mounts the abandoned-cart background watcher globally.
 * The hook itself bails out if the cart is empty or was recently sent.
 */
export function AbandonedCartWatcher() {
  useAbandonedCart()
  // QA7-E1: vacía el carrito si un pago con pasarela quedó CAPTURADO y la página de éxito no cargó.
  useEffect(() => {
    void revisarPagoPendiente(() => useCartStore.getState().clearCart())
    // BAJO: el retorno del pago puede abrir otra pestaña; las demás releen el carrito cuando cambia.
    return escucharCarritoEntrePestanas(() => { void useCartStore.persist.rehydrate() })
  }, [])
  return null
}

/** Watcher de alerta de wishlist (mismo hook que en App original). */
export function WishlistAlertWatcher() {
  useWishlistAlert()
  return null
}

/** Aplica branding del tenant; el prototipo usa tokens de producción. */
export function BrandingInit() {
  const { pathname } = useLocation()
  if (esRutaPrototipo(pathname) || esRutaVendedorFigma(pathname) || esRutaVisitanteFigma(pathname)) return null
  return <BrandingFetch />
}

function BrandingFetch() {
  useBranding()
  return null
}

/** Banner para aplicar update del SW sin reload silencioso mid-wizard. */
export function ServiceWorkerRefresh() {
  const { t } = useTranslation()
  const [disponible, setDisponible] = useState(false)
  // Está fuera del BrowserRouter: la ruta se lee del navegador cuando llega el aviso.
  const pathname = globalThis.location?.pathname ?? '/'

  useEffect(() => {
    function avisar() {
      setDisponible(true)
    }
    globalThis.addEventListener('sw-update-available', avisar)
    return () => globalThis.removeEventListener('sw-update-available', avisar)
  }, [])

  if (!disponible) return null

  if (esRutaVisitante(pathname, esRutaClaudeclick(pathname))) {
    // Visitante con sesión (sin sesión se actualiza solo): aviso claro derivado de Figma `29:2036`. ⚠️ COMPARTIDO.
    return (
      <div role="status" className="fixed bottom-20 left-1/2 z-[60] flex w-[min(92vw,24rem)] -translate-x-1/2 flex-col gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-[14px] leading-[normal] shadow-[0_8px_24px_rgba(20,23,28,0.12)] md:bottom-6">
        <p className="text-[14px] font-semibold text-hc-n-900">{t('comprador.app.swNueva')}</p>
        <div className="flex gap-2">
          <button
            type="button"
            className="flex-1 rounded-[12px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-3 py-[12px] text-[14px] font-semibold text-hc-n-0"
            onClick={() => {
              void import('@/app/swUpdate').then(({ aplicarSwUpdate }) => aplicarSwUpdate(true))
            }}
          >
            {t('comprador.app.swActualizar')}
          </button>
          <button
            type="button"
            className="flex-1 rounded-[12px] border border-hc-n-200 px-3 py-[11px] text-[14px] font-semibold text-hc-n-900"
            onClick={() => { posponerAvisoSw(); setDisponible(false) }}
          >
            {t('comprador.app.swAhoraNo')}
          </button>
        </div>
      </div>
    )
  }

  return (
    <div
      className="fixed bottom-20 left-1/2 z-[60] flex w-[min(92vw,24rem)] -translate-x-1/2 flex-col gap-2 rounded-xl border border-hc-border bg-hc-surface p-3 shadow-lg md:bottom-6"
      role="status"
    >
      <p className="text-sm font-medium text-hc-text">{t('comprador.app.swNueva')}</p>
      <div className="flex gap-2">
        <button
          type="button"
          className="min-h-11 flex-1 rounded-[14px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-3 text-sm font-bold text-white"
          onClick={() => {
            void import('@/app/swUpdate').then(({ aplicarSwUpdate }) => aplicarSwUpdate(true))
          }}
        >
          {t('comprador.app.swActualizar')}
        </button>
        <button
          type="button"
          className="min-h-11 flex-1 rounded-[14px] border border-hc-border px-3 text-sm font-medium text-hc-muted"
          onClick={() => { posponerAvisoSw(); setDisponible(false) }}
        >
          {t('comprador.app.swAhoraNo')}
        </button>
      </div>
    </div>
  )
}

/** Inicializa GA4 / PostHog / Clarity una vez al montar si hay consentimiento. */
export function AnalyticsInit() {
  // Sin consentimiento de análisis se borran las cookies propias de medición; si se acepta después,
  // la medición arranca desde la próxima página (no se recupera lo anterior).
  useEffect(() => sincronizarRastreoConConsentimiento(), [])

  useEffect(() => {
    initAnalytics()
    const sesion = useAuthStore.getState()
    identifyUser({
      userId: sesion.userId,
      rol: sesion.userRole,
      empresaId: sesion.empresaId,
    })
  }, [])
  return null
}

/** Título propio para las páginas que no pintan uno (ver `tituloRuta.ts`). */
export function TituloDeRuta() {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const clave = claveTituloRuta(pathname)
  return clave ? <Helmet><title>{`${t(clave)} | HotClick`}</title></Helmet> : null
}

/** Fallback de `Suspense`: visitante con la espera de Figma, paneles y landings con el `PageLoader` de siempre. */
export function CargaDeRuta() {
  const { pathname } = useLocation()
  return esRutaVisitante(pathname, esRutaClaudeclick(pathname)) ? <PageLoaderFigma /> : <PageLoader />
}
