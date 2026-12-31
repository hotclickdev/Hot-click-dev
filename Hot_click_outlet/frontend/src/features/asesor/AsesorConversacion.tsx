import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import type { PlanConfig } from '@/prototipo/compartido/plan'
import useAuthStore from '@/store/authStore'
import useAsesorStore, { type MensajeAsesor } from './asesorStore'
import AsesorMensaje from './AsesorMensaje'
import AsesorSoporte from './AsesorSoporte'
import { ChipsAsesor, Pensando } from './piezasAsesor'

/** Lo que lee el lector de pantalla: el paso actual y, cuando termina, la respuesta completa (nunca palabra por palabra). */
function useAnuncio(ultimo: MensajeAsesor | undefined): string {
  const { t } = useTranslation()
  const enviando = useAsesorStore((s) => s.enviando)
  const paso = useAsesorStore((s) => s.paso)
  const soporteAbierto = useAsesorStore((s) => s.soporteAbierto)
  if (enviando) return paso || t('asesor.pensando')
  if (soporteAbierto) return t('asesor.soporte.titulo')
  return ultimo?.rol === 'assistant' && ultimo.escribiendo !== undefined ? ultimo.texto.replaceAll('**', '') : ''
}

export default function AsesorConversacion({ plan }: { plan: PlanConfig }) {
  const { t } = useTranslation()
  const nombre = useAuthStore((s) => s.userName)
  const mensajes = useAsesorStore((s) => s.mensajes)
  const cargando = useAsesorStore((s) => s.cargando)
  const enviando = useAsesorStore((s) => s.enviando)
  const paso = useAsesorStore((s) => s.paso)
  const soporteAbierto = useAsesorStore((s) => s.soporteAbierto)
  const listaRef = useRef<HTMLDivElement>(null)
  const contenidoRef = useRef<HTMLDivElement>(null)
  const ultimo = mensajes.at(-1)
  const anuncio = useAnuncio(ultimo)
  const respondiendo = enviando && ultimo?.rol === 'assistant' && ultimo.escribiendo === true

  // Sigue el final de la conversación mientras crece, salvo que la persona haya subido a leer algo anterior.
  useEffect(() => {
    const lista = listaRef.current
    const contenido = contenidoRef.current
    if (!lista || !contenido || typeof ResizeObserver === 'undefined') return undefined
    let pegado = true
    const alBajar = () => { pegado = lista.scrollHeight - lista.scrollTop - lista.clientHeight < 80 }
    const observador = new ResizeObserver(() => { if (pegado) lista.scrollTop = lista.scrollHeight })
    lista.addEventListener('scroll', alBajar, { passive: true })
    observador.observe(contenido)
    return () => { lista.removeEventListener('scroll', alBajar); observador.disconnect() }
  }, [])

  return (
    <div ref={listaRef} className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-4 py-4">
      <p className="sr-only" role="status" aria-live="polite">{anuncio}</p>
      <div ref={contenidoRef} role="log" aria-live="off" aria-label={t('asesor.conversacion')} className="flex flex-col gap-4">
        {cargando && mensajes.length === 0 ? <Pensando texto={t('asesor.cargando')} /> : null}
        {!cargando && mensajes.length === 0 ? (
          <div className="flex flex-col gap-3">
            <p className="font-display text-[17px] font-bold">
              {nombre ? t('asesor.vacio.saludoNombre', { nombre: nombre.split(' ')[0] }) : t('asesor.vacio.saludo')}
            </p>
            <p className="text-sm text-hc-muted">{t('asesor.vacio.texto')}</p>
            <ChipsAsesor />
          </div>
        ) : null}
        {mensajes.map((m) => <AsesorMensaje key={m.id} mensaje={m} plan={plan} ultimo={m === ultimo} />)}
        {enviando && !respondiendo ? <Pensando texto={paso || t('asesor.pensando')} /> : null}
        {soporteAbierto && !enviando ? <AsesorSoporte plan={plan} /> : null}
      </div>
    </div>
  )
}
