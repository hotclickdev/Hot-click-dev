import { useState } from 'react'
import { anchoBarra, VERIFICAR } from './contador'
import { BarraAvance, BOTON_SECUNDARIO, Chip } from './piezas'

/** Etiqueta para todo valor que el dueño configuró y nadie verificó. */
export function EtiquetaVerificar() {
  return (
    <Chip tono="aviso">{VERIFICAR}</Chip>
  )
}

export function BarraProgreso({ pct, etiqueta, superado }: { pct: number; etiqueta: string; superado?: boolean }) {
  return <BarraAvance pct={anchoBarra(pct)} valor={`${String(pct).replace('.', ',')} %`} etiqueta={etiqueta} superado={superado} />
}

/** Copia un texto al portapapeles. Nunca envía nada a ningún lado. */
export function BotonCopiar({ texto, etiqueta = 'Copiar' }: { texto: string; etiqueta?: string }) {
  const [copiado, setCopiado] = useState(false)
  async function copiar() {
    try {
      await navigator.clipboard.writeText(texto)
      setCopiado(true)
      window.setTimeout(() => setCopiado(false), 1500)
    } catch (err) {
      console.error(err)
    }
  }
  return (
    <button type="button" className={`${BOTON_SECUNDARIO} min-h-9 px-3 text-xs`} onClick={copiar} aria-label={`${etiqueta}: ${texto.slice(0, 40)}`}>
      {copiado ? 'Copiado' : etiqueta}
    </button>
  )
}

export function AvisoLegal({ texto }: { texto: string }) {
  return (
    <p role="note" className="flex items-start gap-2 rounded-[14px] border border-hc-blue-100 bg-hc-blue-50 px-3.5 py-2.5 text-sm font-semibold text-hc-blue-600">
      <svg aria-hidden="true" viewBox="0 0 24 24" className="mt-0.5 size-4 shrink-0" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 11v5M12 8h.01" />
      </svg>
      <span>{texto}</span>
    </p>
  )
}
