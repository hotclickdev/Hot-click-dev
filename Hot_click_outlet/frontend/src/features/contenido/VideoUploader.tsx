import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { contenidoService, type VideoSubido } from '@/services/contenidoService'
import { claveErrorContenido, clasificarErrorContenido } from './contenidoErrores'
import { BTN_CONTORNO, TEXTO_ERROR } from './estilos'

export type VideoActual = { clave: string; url: string | null; poster: string | null; enRevision: boolean }

type Props = Readonly<{
  habilitado: boolean
  actual: VideoActual | null
  onSubido: (v: VideoSubido) => void
  onQuitar: () => void
  /** 503 VIDEO_NO_DISPONIBLE: la pantalla ofrece pasar a «Pegar enlace». */
  onIrAEnlace: () => void
  /** La pantalla apaga el campo del enlace mientras este video sube. */
  onSubiendoCambio: (subiendo: boolean) => void
}>

/** Un video por contenido: barra de progreso mientras sube y mensaje del servidor si lo rechaza. */
export default function VideoUploader({ habilitado, actual, onSubido, onQuitar, onIrAEnlace, onSubiendoCambio }: Props) {
  const { t } = useTranslation()
  const entrada = useRef<HTMLInputElement | null>(null)
  const subiendoRef = useRef(false)
  const [progreso, setProgreso] = useState<number | null>(null)
  const [error, setError] = useState<{ mensaje: string; sugerirEnlace: boolean } | null>(null)

  async function alElegir(lista: FileList | null) {
    const file = lista?.[0]
    if (entrada.current) entrada.current.value = ''
    if (!file || subiendoRef.current) return
    subiendoRef.current = true
    onSubiendoCambio(true)
    setError(null)
    setProgreso(0)
    try {
      onSubido(await contenidoService.subirVideo(file, setProgreso))
    } catch (err) {
      const e = clasificarErrorContenido(err)
      setError({
        mensaje: e.mensaje ?? t(`contenido.errores.${claveErrorContenido(e)}`),
        sugerirEnlace: e.categoria === 'VIDEO_NO_DISPONIBLE',
      })
    } finally {
      subiendoRef.current = false
      onSubiendoCambio(false)
      setProgreso(null)
    }
  }

  const subiendo = progreso !== null

  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-hc-muted">{t('contenido.medios.videoAyuda')}</p>
      {actual ? (
        <div className="flex flex-col gap-2 rounded-[14px] border border-hc-border bg-hc-surface p-3">
          {actual.poster && <img src={actual.poster} alt={t('contenido.medios.videoPosterAlt')} className="aspect-video w-full rounded-[10px] object-cover" />}
          <p role="status" className="text-sm font-semibold text-hc-success-text">
            {actual.enRevision ? t('contenido.medios.videoListoRevision') : t('contenido.medios.videoListo')}
          </p>
          {actual.enRevision && (
            <span className="inline-flex w-fit rounded-full bg-hc-warning-bg px-2.5 py-0.5 text-xs font-semibold text-hc-warning">
              {t('contenido.medios.enRevision')}
            </span>
          )}
          <button type="button" className={`${BTN_CONTORNO} w-fit`} onClick={onQuitar}>{t('contenido.medios.quitarVideo')}</button>
        </div>
      ) : (
        <div className="flex flex-col gap-3">
          <input
            ref={entrada}
            type="file"
            accept="video/*"
            className="sr-only"
            tabIndex={-1}
            aria-hidden="true"
            data-testid="contenido-input-video"
            disabled={!habilitado || subiendo}
            onChange={(e) => void alElegir(e.target.files)}
          />
          <button
            type="button"
            className={`${BTN_CONTORNO} w-fit`}
            disabled={!habilitado || subiendo}
            onClick={() => entrada.current?.click()}
          >
            {t('contenido.medios.elegirVideo')}
          </button>
        </div>
      )}

      {subiendo && (
        <div className="flex flex-col gap-1">
          <div className="flex justify-between text-sm text-hc-text">
            <span>{t('contenido.medios.subiendoVideo')}</span>
            <span>{t('contenido.medios.progreso', { porcentaje: progreso })}</span>
          </div>
          <div
            role="progressbar"
            aria-label={t('contenido.medios.subiendoVideo')}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={progreso}
            className="h-2 w-full overflow-hidden rounded-full bg-hc-n-100"
          >
            <div className="h-full bg-hc-n-900 transition-[width]" style={{ width: `${progreso}%` }} />
          </div>
        </div>
      )}

      {error && (
        <div role="alert" className="flex flex-col gap-2">
          <p className={TEXTO_ERROR}>{error.mensaje}</p>
          {error.sugerirEnlace && (
            <button type="button" className="w-fit min-h-11 text-sm font-semibold text-hc-link underline" onClick={onIrAEnlace}>
              {t('contenido.medios.irAEnlace')}
            </button>
          )}
        </div>
      )}
    </div>
  )
}
