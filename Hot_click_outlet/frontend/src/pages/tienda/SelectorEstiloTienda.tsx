import { useId, useRef, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import {
  CLAVES_ESTILO_TIENDA, TEMAS_TIENDA, estiloPerfilTienda, resolverEstiloTienda, type TemaTienda,
} from './tiendaTheme'

/** Opciones del selector: `''` = «Automático» (según la categoría); el resto, las claves de estilo. */
const OPCIONES: readonly string[] = ['', ...CLAVES_ESTILO_TIENDA]

/**
 * Muestra de un patrón: la trama y la forma de tarjeta reales de ese estilo, en colores neutros del propio estilo.
 * No usa los colores de marca del negocio, así que elegir un patrón no se confunde con elegir colores.
 */
export function MuestraPatron({ tema }: { tema: TemaTienda }) {
  return (
    <span
      aria-hidden="true"
      data-testid="muestra-patron"
      data-patron={tema.clave}
      className="flex h-16 w-full items-center justify-center overflow-hidden rounded-[10px] border border-hc-border"
      style={{ background: tema.patron === 'none' ? tema.bg : `${tema.patron}, ${tema.bg}` }}
    >
      <span
        className="flex h-10 w-3/5 flex-col justify-center gap-1 border px-2"
        style={{ backgroundColor: tema.card, borderColor: tema.borde, borderStyle: tema.bordeEstilo, borderRadius: tema.radio }}
      >
        <span className="block h-1.5 w-4/5 rounded-full" style={{ backgroundColor: tema.fg }} />
        <span className="block h-1 w-3/5 rounded-full" style={{ backgroundColor: tema.sub }} />
      </span>
    </span>
  )
}

type Props = {
  /** Estilo guardado: `''` = según la categoría. */
  valor: string
  onCambiar: (estilo: string) => void
  nombreNegocio: string
  categoria: string
  /** Título y ayuda propios (la pantalla «Apariencia de tu tienda» lo llama «Patrón»). */
  titulo?: string
  ayuda?: string
  /** `false` oculta la vista previa propia (cuando la pantalla ya muestra la tienda real). */
  conVistaPrevia?: boolean
  /** Solo lectura (soporte): no se puede elegir otro patrón. */
  soloLectura?: boolean
}

/**
 * Elección del estilo de la tienda con chips y vista previa. Solo cambia las partes de la tienda;
 * los botones y la navegación de HotClick no se tocan.
 */
export default function SelectorEstiloTienda({ valor, onCambiar, nombreNegocio, categoria, titulo, ayuda, conVistaPrevia = true, soloLectura = false }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const tema = TEMAS_TIENDA[resolverEstiloTienda(valor, categoria)]
  const nombre = nombreNegocio.trim() || t('tiendaEstilo.ejemploProducto')
  const grupo = useRef<HTMLDivElement | null>(null)

  /** Flechas: pasan al patrón anterior o siguiente y lo eligen (patrón de radiogroup). */
  function moverConFlechas(e: KeyboardEvent<HTMLDivElement>) {
    if (soloLectura) return
    const paso = e.key === 'ArrowRight' || e.key === 'ArrowDown' ? 1 : e.key === 'ArrowLeft' || e.key === 'ArrowUp' ? -1 : 0
    if (paso === 0) return
    e.preventDefault()
    const i = Math.max(0, OPCIONES.indexOf(valor))
    const siguiente = (i + paso + OPCIONES.length) % OPCIONES.length
    onCambiar(OPCIONES[siguiente])
    requestAnimationFrame(() => grupo.current?.querySelectorAll<HTMLElement>('[role="radio"]')[siguiente]?.focus())
  }

  return (
    <section aria-labelledby={idTitulo} className="mb-4">
      <p id={idTitulo} className="mb-1 text-xs font-medium text-hc-muted">{titulo ?? t('tiendaEstilo.titulo')}</p>
      <p className="mb-2 text-xs text-hc-muted">{ayuda ?? t('tiendaEstilo.ayuda')}</p>
      <div
        ref={grupo}
        role="radiogroup"
        aria-labelledby={idTitulo}
        className="mb-3 grid grid-cols-2 gap-2 sm:grid-cols-3 md:grid-cols-5"
        data-testid="patrones-tienda"
        onKeyDown={moverConFlechas}
      >
        {OPCIONES.map((clave) => {
          const activo = valor === clave
          const temaOpcion = TEMAS_TIENDA[clave === '' ? resolverEstiloTienda('', categoria) : (clave as keyof typeof TEMAS_TIENDA)]
          const nombreOpcion = clave === '' ? t('tiendaEstilo.automatico') : t(`tiendaEstilo.${clave}`)
          return (
            <button
              key={clave || 'auto'}
              type="button"
              role="radio"
              aria-checked={activo}
              tabIndex={clave === (OPCIONES.includes(valor) ? valor : '') ? 0 : -1}
              disabled={soloLectura}
              onClick={() => onCambiar(clave)}
              className={`flex min-h-11 flex-col gap-1.5 rounded-[12px] border bg-hc-surface p-1.5 text-left disabled:opacity-40 ${activo ? 'border-hc-accent ring-2 ring-hc-accent' : 'border-hc-border'}`}
            >
              <MuestraPatron tema={temaOpcion} />
              <span className="px-0.5 text-xs font-medium leading-4 text-hc-text">{nombreOpcion}</span>
            </button>
          )
        })}
      </div>
      {conVistaPrevia && <p className="mb-1 text-xs font-medium text-hc-muted">{t('tiendaEstilo.vistaPrevia')}</p>}
      {conVistaPrevia && <div
        data-testid="vista-previa-estilo"
        data-estilo-tienda={tema.clave}
        className="hc-estilo-tienda flex flex-col gap-3 rounded-xl p-4"
        style={estiloPerfilTienda(tema)}
      >
        <p
          className="font-display text-[18px] font-bold leading-6"
          style={{ textTransform: tema.mayusculas ? 'uppercase' : 'none', letterSpacing: tema.espaciado }}
        >
          {nombre}
        </p>
        <p className="text-[13px]" style={{ color: tema.sub }}>{t('tiendaEstilo.vistaPreviaTexto')}</p>
        <article className="flex flex-col gap-1 border p-3" style={{ backgroundColor: tema.card, borderColor: tema.borde }}>
          <p className="text-[13px] font-medium">{t('tiendaEstilo.ejemploProducto')}</p>
          <p className="text-[12px]" style={{ color: tema.sub }}>{t('tiendaEstilo.ejemploDetalle')}</p>
        </article>
      </div>}
    </section>
  )
}
