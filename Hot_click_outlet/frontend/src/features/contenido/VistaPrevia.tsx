import { useTranslation } from 'react-i18next'
import type { FormularioContenido } from './contenidoValidacion'

type Props = Readonly<{
  form: FormularioContenido
  /** Primera foto, o el póster del video subido. */
  portada: string | null
  nombresProductos: string[]
}>

/** Cómo se verá el contenido. Si todavía no hay título, se marca como «ejemplo». */
export default function VistaPrevia({ form, portada, nombresProductos }: Props) {
  const { t } = useTranslation()
  const sinTitulo = form.titulo.trim() === ''
  const pasos = form.pasos.map((p) => p.trim()).filter(Boolean)

  return (
    <article className="flex flex-col gap-3" data-testid="contenido-vista-previa">
      {portada && <img src={portada} alt="" className="aspect-video w-full rounded-[12px] object-cover" />}
      <div className="flex flex-wrap items-center gap-2">
        {form.tipo && (
          <span className="rounded-full border border-hc-border px-2.5 py-0.5 text-xs font-semibold text-hc-muted">
            {t(`contenido.tipos.${form.tipo}.titulo`)}
          </span>
        )}
        {sinTitulo && (
          <span className="rounded-full bg-hc-warning-bg px-2.5 py-0.5 text-xs font-semibold text-hc-warning">{t('contenido.productos.ejemplo')}</span>
        )}
      </div>
      <h4 className="font-display text-lg font-bold text-hc-text">{sinTitulo ? t('contenido.sinTitulo') : form.titulo}</h4>
      {form.intro.trim() !== '' && <p className="whitespace-pre-line text-sm text-hc-text">{form.intro}</p>}
      {pasos.length > 0 && (
        <ol className="list-decimal pl-5 text-sm text-hc-text">
          {pasos.map((p, i) => <li key={i}>{p}</li>)}
        </ol>
      )}
      {nombresProductos.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {nombresProductos.map((n) => (
            <li key={n} className="rounded-full border border-hc-border px-2.5 py-0.5 text-xs text-hc-text">{n}</li>
          ))}
        </ul>
      )}
    </article>
  )
}
