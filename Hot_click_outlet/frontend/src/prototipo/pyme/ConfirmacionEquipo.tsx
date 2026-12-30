import { useId } from 'react'
import { Boton } from '../compartido/ui'
import { useFocoAlMontar } from './useFocoAlMontar'

type Props = Readonly<{
  nombre: string
  detalle?: string
  pregunta: string
  confirmar: string
  cancelar: string
  guardando: boolean
  onConfirmar: () => void
  onCancelar: () => void
}>

/** Confirmación en la misma pantalla (quitar a un miembro, cancelar una invitación). */
export default function ConfirmacionEquipo({
  nombre, detalle, pregunta, confirmar, cancelar, guardando, onConfirmar, onCancelar,
}: Props) {
  const idTexto = useId()
  const ref = useFocoAlMontar<HTMLFieldSetElement>()
  return (
    <fieldset
      ref={ref}
      tabIndex={-1}
      aria-labelledby={idTexto}
      className="flex w-full flex-col gap-3 rounded-xl border border-hc-border bg-hc-surface p-4 md:max-w-lg"
    >
      <div id={idTexto} className="flex flex-col gap-1">
        <p className="break-words text-sm font-semibold text-hc-text">{nombre}</p>
        {detalle ? <p className="text-[13px] text-hc-muted">{detalle}</p> : null}
        <p className="text-sm text-hc-muted">{pregunta}</p>
      </div>
      <Boton variante="peligro" disabled={guardando} onClick={onConfirmar}>{confirmar}</Boton>
      <Boton variante="contorno" disabled={guardando} onClick={onCancelar}>{cancelar}</Boton>
    </fieldset>
  )
}
