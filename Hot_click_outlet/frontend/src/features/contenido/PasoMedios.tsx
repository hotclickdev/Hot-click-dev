import { useRef, useState } from 'react'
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

/** Teclado de la lista de pestañas: flechas mueven en círculo, Inicio y Fin van a los extremos. */
export function pestanaConTeclado(actual: Pestana, tecla: string): Pestana | null {
  const i = PESTANAS.indexOf(actual)
  if (tecla === 'ArrowRight') return PESTANAS[(i + 1) % PESTANAS.length]
  if (tecla === 'ArrowLeft') return PESTANAS[(i - 1 + PESTANAS.length) % PESTANAS.length]
  if (tecla === 'Home') return PESTANAS[0]
  if (tecla === 'End') return PESTANAS[PESTANAS.length - 1]
  return null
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
  const botonesPestana = useRef<Partial<Record<Pestana, HTMLButtonElement | null>>>({})
  const [aceptadas, setAceptadas] = useState(reglasAceptadas)
  const [subiendo, setSubiendo] = useState(false)
  const enlace = p.form.videoUrl
  const hayVideoSubido = p.form.videoClave !== ''
  const conEnlace = enlace.trim() !== ''

  const entendido = () => { aceptarReglas(); setAceptadas(true) }

  return (
    <div className="flex flex-col gap-4">
      <ReglasFotosCard aceptadas={aceptadas} onAceptar={entendido} />

      <div
        role="tablist"
        aria-label={t('contenido.medios.pestanas')}
        className="flex flex-wrap gap-2"
        onKeyDown={(e) => {
          const nueva = pestanaConTeclado(pestana, e.key)
          if (!nueva) return
          e.preventDefault()
          setPestana(nueva)
          botonesPestana.current[nueva]?.focus()
        }}
      >
        {PESTANAS.map((k) => (
          <button
            key={k}
            type="button"
            role="tab"
            id={`tab-medios-${k}`}
            ref={(el) => { botonesPestana.current[k] = el }}
            aria-selected={pestana === k}
            aria-controls={`panel-medios-${k}`}
            tabIndex={pestana === k ? 0 : -1}
            className={chipOpcion(pestana === k)}
            onClick={() => setPestana(k)}
          >
            {t(ETIQUETA[k])}
          </button>
        ))}
      </div>

      {/* Los tres paneles quedan montados (con hidden): ir a Fotos y volver conserva la subida del video en curso. */}
      <div role="tabpanel" id="panel-medios-fotos" aria-labelledby="tab-medios-fotos" hidden={pestana !== 'fotos'}>
        <FotosUploader
          imagenes={p.form.imagenes}
          enRevision={p.enRevision}
          habilitado={aceptadas}
          onAgregar={p.onFotoAgregada}
          onQuitar={p.onFotoQuitada}
          onReemplazar={p.onFotoReemplazada}
        />
      </div>
      <div role="tabpanel" id="panel-medios-video" aria-labelledby="tab-medios-video" hidden={pestana !== 'video'}>
        {conEnlace ? (
          <p className="text-sm text-hc-muted">{t('contenido.medios.videoExclusivo')}</p>
        ) : (
          <VideoUploader
            habilitado={aceptadas}
            actual={hayVideoSubido ? p.video : null}
            onSubido={p.onVideoSubido}
            onQuitar={p.onVideoQuitado}
            onIrAEnlace={() => setPestana('enlace')}
            onSubiendoCambio={setSubiendo}
          />
        )}
      </div>
      <div role="tabpanel" id="panel-medios-enlace" aria-labelledby="tab-medios-enlace" hidden={pestana !== 'enlace'}>
        {hayVideoSubido ? (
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
              disabled={subiendo}
              onChange={(e) => p.onCambio({ videoUrl: e.target.value })}
            />
            <p id="contenido-enlace-ayuda" className="text-xs text-hc-muted">
              {subiendo ? t('contenido.medios.subiendoVideo') : t('contenido.medios.enlaceAyuda')}
            </p>
            {p.errores.video && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.video}`)}</p>}
          </div>
        )}
      </div>

      {p.errores.imagenes && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.imagenes}`, { max: 5 })}</p>}
      {p.errores.videoDoble && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.videoDoble}`)}</p>}
      {p.errores.medios && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${p.errores.medios}`)}</p>}
    </div>
  )
}
