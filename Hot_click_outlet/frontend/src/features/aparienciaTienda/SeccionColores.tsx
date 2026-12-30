import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import {
  CLAVES_COLOR, PALETAS_SUGERIDAS, aplicarPaleta, normalizarHex, paletaActiva, textoSobreColor, type ClaveColor, type ColoresMarca,
} from './colores'

type Props = {
  /** Lo que hay escrito en cada campo (puede ser un hex a medias). */
  colores: ColoresMarca
  /** Solo lectura (soporte): no se puede cambiar la paleta ni los colores. */
  soloLectura?: boolean
  onCambiar: (colores: ColoresMarca) => void
}

/** Colores de la tienda: paletas sugeridas sobrias o los colores de la marca, con aviso de contraste (AA) del texto. */
export default function SeccionColores({ colores, soloLectura = false, onCambiar }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const activa = paletaActiva(colores)
  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.colores.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.colores.ayuda')}</p>

      <h3 className="mt-4 text-sm font-semibold text-hc-text">{t('aparienciaTienda.colores.sugeridas')}</h3>
      <ul className="mt-2 grid grid-cols-2 gap-2 md:grid-cols-3" data-testid="paletas-sugeridas">
        {PALETAS_SUGERIDAS.map((paleta) => {
          const nombre = t(`aparienciaTienda.colores.paletas.${paleta.id}`)
          return (
            <li key={paleta.id}>
              <button
                type="button"
                aria-pressed={activa === paleta.id}
                aria-label={t('aparienciaTienda.colores.usarPaleta', { nombre })}
                disabled={soloLectura}
                onClick={() => onCambiar(aplicarPaleta(paleta))}
                className={`flex min-h-11 w-full items-center gap-2 rounded-[12px] border bg-hc-surface px-3 py-2 text-left text-sm text-hc-text disabled:opacity-40 ${activa === paleta.id ? 'border-hc-accent ring-2 ring-hc-accent' : 'border-hc-border'}`}
              >
                <span className="flex shrink-0" aria-hidden="true">
                  {CLAVES_COLOR.map((k) => <span key={k} className="-ml-1 size-5 rounded-full border border-hc-border first:ml-0" style={{ backgroundColor: paleta[k] }} />)}
                </span>
                <span className="min-w-0 flex-1 truncate font-medium">{nombre}</span>
              </button>
            </li>
          )
        })}
      </ul>

      <h3 className="mt-5 text-sm font-semibold text-hc-text">{t('aparienciaTienda.colores.propios')}</h3>
      <div className="mt-2 flex flex-col gap-4">
        {CLAVES_COLOR.map((clave) => (
          <CampoColor key={clave} clave={clave} valor={colores[clave]} soloLectura={soloLectura} onCambiar={(v) => onCambiar({ ...colores, [clave]: v })} />
        ))}
      </div>
    </section>
  )
}

function CampoColor({ clave, valor, soloLectura = false, onCambiar }: { clave: ClaveColor; valor: string; soloLectura?: boolean; onCambiar: (valor: string) => void }) {
  const { t } = useTranslation()
  const id = useId()
  const hex = normalizarHex(valor)
  const nombre = t(`aparienciaTienda.colores.campos.${clave}.nombre`)
  const aviso = hex ? textoSobreColor(hex) : null
  const idAyuda = `${id}-ayuda`
  return (
    <div>
      <label htmlFor={id} className="text-sm font-medium text-hc-text">{nombre}</label>
      <p className="text-xs text-hc-muted">{t(`aparienciaTienda.colores.campos.${clave}.uso`)}</p>
      <div className="mt-1 flex items-center gap-2">
        <input
          type="color"
          value={(hex ?? '#000000').toLowerCase()}
          disabled={soloLectura}
          onChange={(e) => onCambiar(e.target.value.toUpperCase())}
          aria-label={t('aparienciaTienda.colores.selector', { color: nombre })}
          className="size-11 shrink-0 cursor-pointer rounded-[10px] border border-hc-border bg-hc-surface p-1 disabled:cursor-not-allowed disabled:opacity-40"
        />
        <input
          id={id}
          type="text"
          value={valor}
          maxLength={7}
          spellCheck={false}
          autoComplete="off"
          disabled={soloLectura}
          onChange={(e) => onCambiar(e.target.value)}
          aria-invalid={hex ? undefined : true}
          aria-describedby={idAyuda}
          placeholder="#RRGGBB"
          className="min-h-11 w-32 rounded-[12px] border border-hc-border bg-hc-surface px-3 font-mono text-sm uppercase text-hc-text"
        />
        {aviso && (
          <span
            className="flex min-h-11 min-w-11 items-center justify-center rounded-[10px] border border-hc-border px-3 text-sm font-semibold"
            style={{ backgroundColor: hex ?? undefined, color: aviso.texto }}
            aria-hidden="true"
          >
            Aa
          </span>
        )}
      </div>
      <p id={idAyuda} role={hex ? undefined : 'alert'} className={`mt-1 text-xs ${hex ? 'text-hc-muted' : 'text-hc-danger'}`}>
        {hex && aviso
          ? t(aviso.ajustado ? 'aparienciaTienda.colores.textoAjustado' : 'aparienciaTienda.colores.textoCumple', { razon: aviso.razon.toFixed(1) })
          : t('aparienciaTienda.colores.formato')}
      </p>
    </div>
  )
}
