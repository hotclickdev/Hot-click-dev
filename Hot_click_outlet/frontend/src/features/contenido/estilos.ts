/** Clases compartidas de Contenido. Tokens de hotclick-tokens.css; un solo acento (el botón principal rojo). */
const FOCO = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600'

export const BTN_PRIMARIO = `inline-flex min-h-11 items-center justify-center rounded-[14px] bg-hc-primary-boton px-4 text-sm font-bold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:cursor-not-allowed disabled:bg-hc-primary-boton-inactivo ${FOCO}`
export const BTN_CONTORNO = `inline-flex min-h-11 items-center justify-center rounded-[14px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text hover:border-hc-n-400 disabled:cursor-not-allowed disabled:opacity-50 ${FOCO}`
export const ENLACE = `font-semibold text-hc-link underline underline-offset-2 ${FOCO}`
export const CAMPO = `min-h-11 w-full rounded-[12px] border border-hc-border bg-hc-surface px-3 py-2 text-sm text-hc-text outline-none focus:border-hc-blue-600 ${FOCO}`
export const TARJETA = 'rounded-[14px] border border-hc-border bg-hc-surface p-4'
export const TEXTO_ERROR = 'text-sm text-hc-primary-text'

const CHIP_BASE = `inline-flex min-h-9 items-center rounded-full px-3.5 py-1.5 text-[13px] font-semibold ${FOCO}`
export const chipOpcion = (activo: boolean) =>
  `${CHIP_BASE} ${activo ? 'bg-hc-primary-boton text-white' : 'border border-hc-border bg-hc-surface text-hc-text hover:border-hc-n-400'}`

export const CHIP_ESTADO: Record<string, string> = {
  BORRADOR: 'border border-hc-border bg-hc-n-100 text-hc-muted',
  EN_REVISION: 'bg-hc-warning-bg text-hc-warning',
  PUBLICADO: 'bg-hc-success-bg text-hc-success-text',
  RECHAZADO: 'bg-hc-danger-bg text-hc-primary-text',
}
