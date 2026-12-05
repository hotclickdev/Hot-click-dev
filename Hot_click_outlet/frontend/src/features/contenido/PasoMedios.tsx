import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { VideoSubido } from '@/services/contenidoService'
import { CAMPO, chipOpcion, TEXTO_ERROR } from './estilos'
import FotosUploader from './FotosUploader'
import ReglasFotosCard from './ReglasFotosCard'
import VideoUploader, { type VideoActual } from './VideoUploader'
import { aceptarReglas, reglasAceptadas } from './reglasFotos'
import type { ErroresContenido, FormularioContenido } from './contenidoValidacion'

type Pestana = 'fotos' | 'video' | 'enlace'
const PESTANAS: readonly Pestana[] = ['fotos', 'video', 'enlace']
const ETIQUETA: Record<Pestana, string> = {
  fotos: 'contenido.medios.fotos',
  video: 'contenido.medios.subirVideo',
  enlace: 'contenido.medios.pegarEnlace',
}

type Props = Readonly<{
  form: FormularioContenido
  errores: ErroresContenido
  enRevision: ReadonlySet<string>
  video: VideoActual | null
  onCambio: (cambios: Partial<FormularioContenido>) => void
  onFotoAgregada: (url: string, enRevision: boolean) => void
  onFotoQuitada: (url: string) => void
  onFotoReemplazada: (vieja: string, nueva: string, enRevision: boolean) => void
  onVideoSubido: (v: VideoSubido) => void
  onVideoQuitado: () => void
}>

/** Paso 2: reglas visibles, y tres pestañas (Fotos, Subir video, Pegar enlace). */
export default function PasoMedios(p: Props) {
  const { t } = useTranslation()
  const [pestana, setPestana] = useState<Pestana>('fotos')
  const [aceptadas, setAceptadas] = useState(reglasAceptadas)
  const enlace = p.form.videoUrl
  const hayVideoSubido = p.form.videoClave !== ''

  const entendido = () => { aceptarReglas(); setAceptadas(true) }

  return (
    <div className="flex flex-col gap-4">
      <ReglasFotosCard aceptadas={aceptadas} onAceptar={entendido} />

      <div role="tablist" aria-label={t('contenido.medios.pestanas')} className="flex flex-wrap gap-2">
        {PESTANAS.map((k) => (
          <button
            key={k}
            type="button"
            role="tab"
            id={`tab-medios-${k}`}
            aria-selected={pestana === k}
            aria-controls={`panel-medios-${k}`}
            className={chipOpcion(pestana === k)}
            onClick={() => setPestana(k)}
          >
            {t(ETIQUETA[k])}
          </button>
        ))}
      </div>

      <div role="tabpanel" id={`panel-medios-${pestana}`} aria-labelledby={`tab-medios-${pestana}`}>
        {pestana === 'fotos' && (
          <FotosUploader
            imagenes={p.form.imagenes}
            enRevision={p.enRevision}
            habilitado={aceptadas}
            onAgregar={p.onFotoAgregada}
            onQuitar={p.onFotoQuitada}
            onReemplazar={p.onFotoReemplazada}
          />
        )}
        {pestana === 'video' && (
          enlace.trim() !== '' ? (
            <p className="text-sm text-hc-muted">{t('contenido.medios.videoExclusivo')}</p>
          ) : (
            <VideoUploader
              habilitado={aceptadas}
              actual={hayVideoSubido ? p.video : null}
              onSubido={p.onVideoSubido}
              onQuitar={p.onVideoQuitado}
              onIrAEnlace={() => setPestana('enlace')}
            />
          )
        )}
        {pestana === 'enlace' && (
          hayVideoSubido ? (
            <p className="text-sm text-hc-muted">{t('contenido.medios.videoExclusivo')}</p>
          ) : (
            <div className="flex flex-col gap-1.5">
              <label htmlFor="contenido-enlace" className="text-sm font-semibold text-hc-text">
                {t('contenido.medios.enlaceEtiqueta')}
              </label>
              <input
                id="contenido-enlace"
                type="url"
                inputMode="url"
                className={CAMPO}
                value={enlace}
                placeholder={t('contenido.medios.enlacePlaceholder')}
                aria-invalid={Boolean(p.errores.video)}
                aria-describedby="contenido-enlace-ayuda"
                onChange={(e) => p.onCambio({ videoUrl: e.target.value })}
              />
              <p id="contenido-enlace-ayuda" className="text-xs text-hc-muted">{t('contenido.medios.enlaceAyuda')}</p>
              {p.errores.video && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.video}`)}</p>}
            </div>
          )
        )}
      </div>

      {p.errores.imagenes && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.imagenes}`, { max: 5 })}</p>}
      {p.errores.videoDoble && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.videoDoble}`)}</p>}
      {p.errores.medios && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.medios}`)}</p>}
    </div>
  )
}
