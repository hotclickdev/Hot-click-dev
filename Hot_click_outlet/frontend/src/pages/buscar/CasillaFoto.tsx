import type { ReactNode } from 'react'

type Props = {
  id: string
  marcada: boolean
  deshabilitada?: boolean
  error?: string | null
  onCambio: () => void
  children: ReactNode
}

/** Casilla de los formularios de `/buscar/foto` (permisos y negocios a avisar). Siempre nace desmarcada. */
export default function CasillaFoto({ id, marcada, deshabilitada = false, error = null, onCambio, children }: Readonly<Props>) {
  return (
    <div>
      <label htmlFor={id} className={`flex min-h-11 items-center gap-3 py-1 text-[13px] leading-[18px] text-hc-n-900 ${deshabilitada ? 'opacity-60' : 'cursor-pointer'}`}>
        <input
          id={id}
          type="checkbox"
          checked={marcada}
          disabled={deshabilitada}
          onChange={onCambio}
          aria-invalid={error != null}
          aria-describedby={error ? `${id}-error` : undefined}
          className="size-5 shrink-0 accent-hc-blue-600"
        />
        <span className="min-w-0">{children}</span>
      </label>
      {error && <p id={`${id}-error`} className="text-[12px] leading-[17px] text-hc-danger">{error}</p>}
    </div>
  )
}
