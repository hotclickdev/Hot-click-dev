import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import type { PuntoMapa } from '@/utils/mapaGoogle'
import { urlGoogleEntrega, urlWaze } from './ubicacionEntrega'

type Props = Readonly<{ punto: PuntoMapa; className?: string }>

const CLASE_BOTON =
  'inline-flex min-h-11 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text'

/** Enlace de entrega: abrir en Google Maps o Waze y copiar el enlace. Solo coordenadas validadas. */
export default function EnlacesEntrega({ punto, className }: Props) {
  const { t } = useTranslation()
  const toast = useToast()
  const [copiado, setCopiado] = useState(false)
  const google = urlGoogleEntrega(punto.latitud, punto.longitud)
  const waze = urlWaze(punto.latitud, punto.longitud)
  if (!google || !waze) return null

  async function copiar() {
    try {
      await navigator.clipboard.writeText(google ?? '')
      setCopiado(true)
      toast({ message: t('admin.recoleccion.enlaceCopiado'), type: 'success' })
    } catch (err: unknown) {
      toast({ message: t('admin.recoleccion.enlaceNoCopiado'), type: 'error' })
      if (import.meta.env.DEV) console.warn('[recoleccion] copiar enlace', err instanceof Error ? err.name : 'error')
    }
  }

  return (
    <div className={`flex flex-col gap-2 sm:flex-row sm:flex-wrap ${className ?? ''}`} role="group" aria-label={t('admin.recoleccion.enlaceEntrega')}>
      <a href={google} target="_blank" rel="noopener noreferrer" className={CLASE_BOTON}>
        {t('admin.recoleccion.abrirGoogle')}
      </a>
      <a href={waze} target="_blank" rel="noopener noreferrer" className={CLASE_BOTON}>
        {t('admin.recoleccion.abrirWaze')}
      </a>
      <button type="button" className={CLASE_BOTON} onClick={() => { void copiar() }}>
        {copiado ? t('admin.recoleccion.copiado') : t('admin.recoleccion.copiarEnlace')}
      </button>
    </div>
  )
}
