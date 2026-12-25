import { useCallback, useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { trasCargaInactiva } from '@/app/swUpdate'
import { useModuloDiferido } from '@/hooks/useModuloDiferido'
import { esRutaClaudeclick } from '@/utils/rutaPrototipo'
import {
  EVENTO_ABRIR_PREFERENCIAS_COOKIES,
  consentDesdeCategorias,
  getCookieConsent,
  setCookieConsent,
  type CookieConsent,
} from '@/utils/cookieConsent'
import { EVENTO_ABRIR_PREFERENCIAS_COOKIES as EVENTO_PREFERENCIAS_PIE } from '@/components/ui/cookies/preferenciasCookiesApi'
import HojaPreferenciasCookies from '@/components/ui/cookies/HojaPreferenciasCookies'
import { BarraCookies } from '@/components/ui/cookies/BarraCookies'

const importarBarraAnimada = () => import('@/components/ui/cookies/BarraCookiesAnimada')

/**
 * Banner de cookies compacto (boceto 14 de demo-0410): 2 líneas y 2 botones («Configurar» secundario y
 * «Aceptar todo» en n900, no rojo). «Solo esenciales» vive en la hoja de preferencias.
 * Es una región que no roba el foco; la hoja sí atrapa el foco y se cierra con Esc.
 */
export default function CookieBanner({ onConsent }: Readonly<{ onConsent?: (consent: CookieConsent) => void }>) {
  const { pathname } = useLocation()
  const [decidido, setDecidido] = useState(false)
  const [hoja, setHoja] = useState(false)
  const visible = !decidido && !getCookieConsent()
  // La barra sale después de la primera carga: su animación (framer-motion) no compite con el primer pintado.
  const [cargaLista, setCargaLista] = useState(false)
  useEffect(() => trasCargaInactiva(() => setCargaLista(true)), [])
  const { modulo, fallo } = useModuloDiferido(importarBarraAnimada, visible && cargaLista)
  const BarraAnimada = modulo?.default

  useEffect(() => {
    const abrir = () => setHoja(true)
    window.addEventListener(EVENTO_ABRIR_PREFERENCIAS_COOKIES, abrir)
    window.addEventListener(EVENTO_PREFERENCIAS_PIE, abrir)
    return () => {
      window.removeEventListener(EVENTO_ABRIR_PREFERENCIAS_COOKIES, abrir)
      window.removeEventListener(EVENTO_PREFERENCIAS_PIE, abrir)
    }
  }, [])

  const guardar = useCallback((consent: CookieConsent) => {
    setCookieConsent(consent)
    setDecidido(true)
    setHoja(false)
    onConsent?.(consent)
  }, [onConsent])

  const cerrarHoja = useCallback(() => setHoja(false), [])
  const abrirHoja = () => setHoja(true)
  const aceptarTodo = () => guardar(consentDesdeCategorias(true, true))

  if (esRutaClaudeclick(pathname)) return null

  return (
    <>
      {BarraAnimada && <BarraAnimada visible={visible && !hoja} onConfigurar={abrirHoja} onAceptarTodo={aceptarTodo} />}
      {fallo && visible && !hoja && <BarraCookies onConfigurar={abrirHoja} onAceptarTodo={aceptarTodo} />}
      <HojaPreferenciasCookies
        key={String(hoja)}
        abierta={hoja}
        analiticaInicial={getCookieConsent()?.analytics ?? false}
        onCerrar={cerrarHoja}
        onGuardar={(analitica) => guardar(consentDesdeCategorias(analitica, false))}
        onSoloEsenciales={() => guardar(consentDesdeCategorias(false, false))}
      />
    </>
  )
}
