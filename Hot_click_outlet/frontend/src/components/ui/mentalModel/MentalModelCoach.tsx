import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import useAuthStore from '@/store/authStore'
import { getAvailableModes, MODE_PREF_KEY } from '@/utils/modes'
import useTenantStore from '@/store/tenantStore'
import { ALTO_TOOLTIP_ESTIMADO, estiloHueco, estiloTooltip, rectDeAncla, type MmRect } from './mmOverlay'
import { claveTextoBienvenida, claveTituloBienvenida, textoBotonPaso } from './coachTextos'
import {
  autoSpotlightOmitido,
  coachPermitido,
  esRutaVendedor,
  esRutaVisitante,
  guiaPara,
  marcarPantallaVista,
  marcarWelcomeHecho,
  marcarWelcomeSellerHecho,
  marcarWelcomeVisitanteHecho,
  mmApagado,
  setMmApagado,
  welcomeHecho,
  welcomeSellerHecho,
  welcomeVisitanteHecho,
  type MmPaso,
} from './mmRegistry'

type Fase = 'idle' | 'welcome' | 'modos' | 'spotlight'

/**
 * Coach Mental Model: bienvenida + spotlight por pantalla (máx 3 focos).
 * En vendedor se dispara al entrar a cada pestaña (si no está apagado en Opciones).
 */
export default function MentalModelCoach() {
  const { t } = useTranslation()
  const location = useLocation()
  const navigate = useNavigate()
  const userRole = useAuthStore((s) => s.userRole)
  const userName = useAuthStore((s) => s.userName)
  const permissions = useAuthStore((s) => s.permissions)
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const impersonando = useAuthStore((s) => s.impersonando)
  const planNombre = useTenantStore((s) => s.planNombre)

  const [fase, setFase] = useState<Fase>('idle')
  const [pasoIdx, setPasoIdx] = useState(0)
  const [pasos, setPasos] = useState<readonly MmPaso[]>([])
  const [rect, setRect] = useState<MmRect | null>(null)
  const [forzar, setForzar] = useState(false)
  const tarjeta = useRef<HTMLDivElement>(null)
  const [altoTarjeta, setAltoTarjeta] = useState(ALTO_TOOLTIP_ESTIMADO)

  const path = location.pathname
  const esSeller = esRutaVendedor(path)
  const esVisitante = esRutaVisitante(path)

  const recalcular = useCallback((ancla: string) => {
    setRect(rectDeAncla(ancla))
  }, [])

  const cerrarSpotlight = useCallback(() => {
    marcarPantallaVista(path)
    setFase('idle')
    setPasos([])
    setPasoIdx(0)
    setForzar(false)
  }, [path])

  const iniciarSpotlight = useCallback((forzado = false) => {
    if (mmApagado()) return
    const guia = guiaPara(path, userRole)
    if (!guia || guia.pasos.length === 0) return
    if (!forzado && autoSpotlightOmitido(path)) return
    setPasos(guia.pasos.slice(0, 3))
    setPasoIdx(0)
    setFase('spotlight')
    setForzar(forzado)
  }, [path, userRole])

  // Primera visita / cambio de pestaña: welcome (una vez) o spotlight de la ruta.
  useEffect(() => {
    if (mmApagado()) return
    if (!coachPermitido(path, impersonando)) return

    if (esVisitante) {
      if (!welcomeVisitanteHecho()) {
        const t = setTimeout(() => setFase('welcome'), 500)
        return () => clearTimeout(t)
      }
      const t = setTimeout(() => iniciarSpotlight(false), 700)
      return () => clearTimeout(t)
    }

    if (esSeller) {
      if (!welcomeSellerHecho()) {
        const t = setTimeout(() => setFase('welcome'), 500)
        return () => clearTimeout(t)
      }
      const t = setTimeout(() => iniciarSpotlight(false), 700)
      return () => clearTimeout(t)
    }

    if (!path.startsWith('/admin')) return
    if (!guiaPara(path, userRole)) return
    if (!welcomeHecho()) {
      const t = setTimeout(() => setFase('welcome'), 600)
      return () => clearTimeout(t)
    }
    const t = setTimeout(() => iniciarSpotlight(false), 800)
    return () => clearTimeout(t)
  }, [path, esSeller, esVisitante, iniciarSpotlight, impersonando])

  useEffect(() => {
    const handler = () => {
      if (esVisitante) marcarWelcomeVisitanteHecho()
      else if (esSeller) marcarWelcomeSellerHecho()
      else marcarWelcomeHecho()
      iniciarSpotlight(true)
    }
    globalThis.addEventListener('hc-open-tour', handler as EventListener)
    return () => globalThis.removeEventListener('hc-open-tour', handler as EventListener)
  }, [iniciarSpotlight, esSeller, esVisitante])

  useEffect(() => {
    if (fase !== 'spotlight' || pasos.length === 0) return
    const ancla = pasos[pasoIdx]?.ancla ?? ''
    recalcular(ancla)
    const onMove = () => recalcular(ancla)
    window.addEventListener('scroll', onMove, true)
    window.addEventListener('resize', onMove)
    const id = window.setInterval(onMove, 400)
    return () => {
      window.removeEventListener('scroll', onMove, true)
      window.removeEventListener('resize', onMove)
      window.clearInterval(id)
    }
  }, [fase, pasoIdx, pasos, recalcular])

  useEffect(() => {
    if (fase === 'idle') return
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      if (fase === 'spotlight') {
        cerrarSpotlight()
        return
      }
      if (esVisitante) marcarWelcomeVisitanteHecho()
      else if (esSeller) marcarWelcomeSellerHecho()
      else marcarWelcomeHecho()
      setFase('idle')
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [fase, cerrarSpotlight, esSeller, esVisitante])

  // Se mide la tarjeta real para ponerla donde no tape el ancla.
  useLayoutEffect(() => {
    const alto = tarjeta.current?.offsetHeight
    if (alto && alto !== altoTarjeta) setAltoTarjeta(alto)
  })

  if (fase === 'idle' || mmApagado() || impersonando) return null

  if (fase === 'welcome' || fase === 'modos') {
    const varianteWelcome = esVisitante ? 'visitante' : esSeller ? 'seller' : 'admin'
    return (
      <WelcomeModal
        fase={fase}
        variante={varianteWelcome}
        userName={userName}
        modes={getAvailableModes(userRole ?? '', permissions, { empresaSlug, planNombre })}
        onTour={() => {
          if (esVisitante) marcarWelcomeVisitanteHecho()
          else if (esSeller) marcarWelcomeSellerHecho()
          else marcarWelcomeHecho()
          iniciarSpotlight(true)
        }}
        onModos={() => setFase('modos')}
        onOmitir={() => {
          if (esVisitante) marcarWelcomeVisitanteHecho()
          else if (esSeller) marcarWelcomeSellerHecho()
          else marcarWelcomeHecho()
          marcarPantallaVista(path)
          setFase('idle')
        }}
        onElegirModo={(modePath, modeId) => {
          localStorage.setItem(MODE_PREF_KEY, modeId)
          marcarWelcomeHecho()
          setFase('idle')
          navigate(modePath, { replace: true })
        }}
        onVolver={() => setFase('welcome')}
      />
    )
  }

  const paso = pasos[pasoIdx]
  if (!paso) return null
  const esUltimo = pasoIdx >= pasos.length - 1

  return (
    <div className="fixed inset-0 z-[100]" role="dialog" aria-modal="true" aria-labelledby="mm-titulo">
      <div style={estiloHueco(rect)} aria-hidden />
      <div
        ref={tarjeta}
        className="rounded-2xl border border-hc-border bg-hc-surface p-4 shadow-xl"
        style={estiloTooltip(rect, altoTarjeta)}
      >
        <p id="mm-titulo" className="text-sm font-bold text-hc-text">{paso.titulo}</p>
        <p className="mt-1 text-xs leading-relaxed text-hc-muted">{paso.texto}</p>
        <div className="mt-3 flex items-center gap-2">
          <span className="text-[10px] text-hc-muted">
            {pasoIdx + 1} / {pasos.length}
          </span>
          <div className="ml-auto flex gap-2">
            <button
              type="button"
              onClick={() => {
                // Omitir = no volver a mostrar guías en otras pantallas (se reactivan desde Ayuda).
                setMmApagado(true)
                cerrarSpotlight()
              }}
              className="min-h-10 rounded-xl bg-hc-surface-2 px-3 text-xs font-medium text-hc-muted"
            >
              {t('admin.vendedor.guias.paso.omitir')}
            </button>
            <button
              type="button"
              onClick={() => {
                if (esUltimo) cerrarSpotlight()
                else setPasoIdx((i) => i + 1)
              }}
              className="min-h-10 rounded-xl bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-4 text-xs font-bold text-white"
            >
              {t(`admin.vendedor.guias.paso.${textoBotonPaso(esUltimo, forzar)}`)}
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}

function WelcomeModal({
  fase,
  variante,
  userName,
  modes,
  onTour,
  onModos,
  onOmitir,
  onElegirModo,
  onVolver,
}: {
  fase: 'welcome' | 'modos'
  variante: 'admin' | 'seller' | 'visitante'
  userName: string | null
  modes: { id: string; label: string; sub: string; path: string }[]
  onTour: () => void
  onModos: () => void
  onOmitir: () => void
  onElegirModo: (path: string, id: string) => void
  onVolver: () => void
}) {
  const { t } = useTranslation()
  const nombre = userName?.split(' ')[0]
  const titulo = claveTituloBienvenida(variante, nombre)
  const tituloWelcome = titulo.valores ? t(titulo.clave, titulo.valores) : t(titulo.clave)
  const textoWelcome = t(claveTextoBienvenida(variante))
  return (
    <div
      className="fixed inset-0 z-[100] flex items-center justify-center p-4"
      style={{ backgroundColor: 'var(--hc-overlay)', backdropFilter: 'blur(4px)' }}
      role="dialog"
      aria-modal="true"
      aria-labelledby="mm-welcome-title"
    >
      <div className="w-full max-w-md rounded-2xl border border-hc-border bg-hc-surface p-6 shadow-2xl">
        {fase === 'welcome' ? (
          <>
            <h2 id="mm-welcome-title" className="font-display text-xl font-bold text-hc-text md:text-2xl">
              {tituloWelcome}
            </h2>
            <p className="mt-2 text-base font-semibold text-hc-text">{t('admin.vendedor.guias.bienvenida.sub')}</p>
            <p className="mt-2 text-sm text-hc-muted">
              {textoWelcome}
            </p>
            <div className="mt-6 flex flex-col gap-3">
              <button
                type="button"
                onClick={onTour}
                className="min-h-12 w-full rounded-[14px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-sm font-bold text-white"
              >
                {t('admin.vendedor.guias.bienvenida.empezar')}
              </button>
              {variante === 'admin' ? (
                <button
                  type="button"
                  onClick={onModos}
                  className="min-h-12 w-full rounded-[14px] border border-hc-primary text-sm font-bold text-hc-primary-text"
                >
                  {t('admin.vendedor.guias.bienvenida.elegirModo')}
                </button>
              ) : null}
              <button
                type="button"
                onClick={onOmitir}
                className="min-h-10 text-sm font-medium text-hc-muted hover:text-hc-text"
              >
                {t('admin.vendedor.guias.bienvenida.omitir')}
              </button>
            </div>
          </>
        ) : (
          <>
            <h2 id="mm-welcome-title" className="font-display text-xl font-bold text-hc-text">
              {t('admin.vendedor.guias.bienvenida.modosTitulo')}
            </h2>
            <p className="mt-2 text-sm text-hc-muted">
              {t('admin.vendedor.guias.bienvenida.modosSub')}
            </p>
            <ul className="mt-4 flex flex-col gap-2">
              {modes.map((m) => (
                <li key={m.id}>
                  <button
                    type="button"
                    onClick={() => onElegirModo(m.path, m.id)}
                    className="flex w-full flex-col rounded-xl border border-hc-border bg-hc-surface-2 px-4 py-3 text-left hover:border-hc-primary"
                  >
                    <span className="text-sm font-bold text-hc-text">{m.label}</span>
                    {m.sub ? <span className="text-xs text-hc-muted">{m.sub}</span> : null}
                  </button>
                </li>
              ))}
            </ul>
            <button
              type="button"
              onClick={onVolver}
              className="mt-4 min-h-10 w-full text-sm font-medium text-hc-muted"
            >
              {t('admin.vendedor.guias.bienvenida.volver')}
            </button>
          </>
        )}
      </div>
    </div>
  )
}
