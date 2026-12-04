import { useTranslation } from 'react-i18next'
import { LIMITES_CONTENIDO } from '@/services/contenidoService'
import { BTN_CONTORNO, CAMPO, TEXTO_ERROR } from './estilos'
import type { ErroresContenido, FormularioContenido } from './contenidoValidacion'

type Props = Readonly<{
  form: FormularioContenido
  errores: ErroresContenido
  onCambio: (cambios: Partial<FormularioContenido>) => void
}>

function Contador({ actual, max }: Readonly<{ actual: number; max: number }>) {
  const { t } = useTranslation()
  return (
    <span className={`text-xs ${actual > max ? 'text-hc-primary-text' : 'text-hc-muted'}`} aria-live="polite">
      {t('contenido.texto.contador', { actual, max })}
    </span>
  )
}

/** Paso 3: título, introducción y pasos, con contador de caracteres. */
export default function PasoTexto({ form, errores, onCambio }: Props) {
  const { t } = useTranslation()
  const cambiarPaso = (i: number, valor: string) => onCambio({ pasos: form.pasos.map((p, j) => (j === i ? valor : p)) })

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-1.5">
        <label htmlFor="contenido-titulo" className="text-sm font-semibold text-hc-text">{t('contenido.texto.tituloEtiqueta')}</label>
        <input
          id="contenido-titulo"
          className={CAMPO}
          value={form.titulo}
          aria-invalid={Boolean(errores.titulo)}
          aria-describedby="contenido-titulo-ayuda"
          onChange={(e) => onCambio({ titulo: e.target.value })}
        />
        <div id="contenido-titulo-ayuda" className="flex justify-between gap-2">
          <span className="text-xs text-hc-muted">{t('contenido.texto.tituloAyuda')}</span>
          <Contador actual={form.titulo.length} max={LIMITES_CONTENIDO.titulo} />
        </div>
        {errores.titulo && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${errores.titulo}`, { max: LIMITES_CONTENIDO.titulo })}</p>}
      </div>

      <div className="flex flex-col gap-1.5">
        <label htmlFor="contenido-intro" className="text-sm font-semibold text-hc-text">{t('contenido.texto.introEtiqueta')}</label>
        <textarea
          id="contenido-intro"
          rows={5}
          className={CAMPO}
          value={form.intro}
          aria-invalid={Boolean(errores.intro)}
          aria-describedby="contenido-intro-ayuda"
          onChange={(e) => onCambio({ intro: e.target.value })}
        />
        <div id="contenido-intro-ayuda" className="flex justify-between gap-2">
          <span className="text-xs text-hc-muted">{t('contenido.texto.introAyuda')}</span>
          <Contador actual={form.intro.length} max={LIMITES_CONTENIDO.intro} />
        </div>
        {errores.intro && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${errores.intro}`, { max: LIMITES_CONTENIDO.intro })}</p>}
      </div>

      <fieldset className="flex flex-col gap-3">
        <legend className="text-sm font-semibold text-hc-text">{t('contenido.texto.pasosTitulo')}</legend>
        {form.pasos.map((paso, i) => (
          <div key={i} className="flex flex-col gap-1.5">
            <label htmlFor={`contenido-paso-${i}`} className="text-xs font-semibold text-hc-muted">{t('contenido.texto.pasoEtiqueta', { n: i + 1 })}</label>
            <div className="flex items-start gap-2">
              <input
                id={`contenido-paso-${i}`}
                className={CAMPO}
                value={paso}
                onChange={(e) => cambiarPaso(i, e.target.value)}
              />
              <button
                type="button"
                className="min-h-11 min-w-11 rounded-[12px] border border-hc-border text-lg text-hc-muted"
                aria-label={t('contenido.texto.quitarPaso', { n: i + 1 })}
                onClick={() => onCambio({ pasos: form.pasos.filter((_, j) => j !== i) })}
              >
                ×
              </button>
            </div>
            <div className="flex justify-end"><Contador actual={paso.length} max={LIMITES_CONTENIDO.paso} /></div>
          </div>
        ))}
        {errores.pasos && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${errores.pasos}`, { max: errores.pasos === 'pasoLargo' ? LIMITES_CONTENIDO.paso : LIMITES_CONTENIDO.pasos })}</p>}
        {form.pasos.length < LIMITES_CONTENIDO.pasos && (
          <button type="button" className={`${BTN_CONTORNO} w-fit`} onClick={() => onCambio({ pasos: [...form.pasos, ''] })}>
            {t('contenido.texto.agregarPaso')}
          </button>
        )}
      </fieldset>
    </div>
  )
}
