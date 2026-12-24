import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Boton } from './ui'
import { productoAutocompletarActivo } from '@/config/featureFlags'
import {
  autocompletarProducto,
  camposARellenar,
  tipoErrorAutocompletar,
  type CamposAutocompletables,
  type ErrorAutocompletar,
  type SugerenciaProducto,
} from './productoAutocompletarApi'

type Props = Readonly<{
  /** Foto elegida en esta sesión (el análisis necesita el archivo). */
  archivo: File | null
  venta: string
  actual: CamposAutocompletables
  onRellenar: (patch: Partial<Record<keyof CamposAutocompletables, string>>) => void
}>

/** «Completar con IA»: sugiere, nunca publica. Solo se muestra con VITE_FF_PRODUCTO_AUTOCOMPLETAR=true. */
export default function AutocompletarIAPanel({ archivo, venta, actual, onRellenar }: Props) {
  const { t } = useTranslation()
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState<ErrorAutocompletar | null>(null)
  const [sugerencia, setSugerencia] = useState<SugerenciaProducto | null>(null)
  const [rellenados, setRellenados] = useState(0)
  const enCurso = useRef(false)

  if (!productoAutocompletarActivo()) return null

  async function completar() {
    if (!archivo || enCurso.current) return
    enCurso.current = true
    setCargando(true)
    setError(null)
    try {
      const s = await autocompletarProducto(archivo, venta)
      const patch = camposARellenar(actual, s)
      setSugerencia(s)
      setRellenados(Object.keys(patch).length)
      if (Object.keys(patch).length) onRellenar(patch)
    } catch (err: unknown) {
      setSugerencia(null)
      setError(tipoErrorAutocompletar(err))
    } finally {
      enCurso.current = false
      setCargando(false)
    }
  }

  const extras = sugerencia
    ? [sugerencia.categoriaSugerida, ...sugerencia.etiquetas].filter(Boolean)
    : []

  return (
    <section
      aria-labelledby="autocompletar-ia-titulo"
      className="flex flex-col gap-2 rounded-2xl border border-hc-border bg-hc-surface p-3"
    >
      <h3 id="autocompletar-ia-titulo" className="text-sm font-semibold text-hc-text">
        {t('productoAutocompletar.titulo')}
      </h3>
      <p className="text-xs text-hc-muted">
        {archivo ? t('productoAutocompletar.ayuda') : t('productoAutocompletar.sinFoto')}
      </p>
      <Boton variante="suave" onClick={() => void completar()} disabled={!archivo || cargando}>
        {cargando ? t('productoAutocompletar.cargando') : t('productoAutocompletar.boton')}
      </Boton>
      <div aria-live="polite" role="status" className="text-xs">
        {cargando ? t('productoAutocompletar.analizando') : null}
        {error === 'limite' ? <p className="text-hc-danger">{t('productoAutocompletar.limite')}</p> : null}
        {error === 'fallo' ? <p className="text-hc-danger">{t('productoAutocompletar.fallo')}</p> : null}
        {sugerencia && !cargando ? (
          <div className="flex flex-col gap-1">
            <p className="font-medium text-hc-accent">
              {rellenados > 0 ? t('productoAutocompletar.sugerido') : t('productoAutocompletar.nadaQueRellenar')}
            </p>
            {extras.length ? (
              <p className="text-hc-muted">
                {t('productoAutocompletar.ideas')} {extras.join(' · ')}
              </p>
            ) : null}
            {sugerencia.ocasionesSugeridas.length ? (
              <p className="text-hc-muted">
                {t('productoAutocompletar.ocasiones')} {sugerencia.ocasionesSugeridas.map((o) => t(`productoAutocompletar.ocasion.${o}`)).join(' · ')}
                <span className="block">{t('productoAutocompletar.ocasionesNota')}</span>
              </p>
            ) : null}
          </div>
        ) : null}
      </div>
    </section>
  )
}
