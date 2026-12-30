import { useEffect, useRef, useState, type Ref } from 'react'

type Props = Readonly<{
  /** Acción de cancelar que ya usa la pantalla: solo se llama con «Sí, cancelar», nunca con el primer toque. */
  onCancelar: () => void
  /** true mientras la pantalla guarda: todos los botones quedan deshabilitados. */
  guardando: boolean
}>

const base = 'flex min-h-11 w-full items-center justify-center rounded-[14px] px-4 py-3 text-sm font-medium disabled:pointer-events-none'

/** Primer toque: «Cancelar pedido» solo abre la pregunta (mismo patrón que MarcarEntregadoNegocio). */
export function BotonCancelarPedido({ onAbrir, guardando, refBoton }: Readonly<{
  onAbrir: () => void
  guardando: boolean
  refBoton?: Ref<HTMLButtonElement>
}>) {
  return (
    <button
      type="button"
      disabled={guardando}
      onClick={onAbrir}
      ref={refBoton}
      className={`${base} text-hc-muted underline disabled:opacity-40`}
    >
      Cancelar pedido
    </button>
  )
}

/** Pregunta: «Sí, cancelar» llama a la acción una sola vez; «No, volver» cierra sin tocar nada. */
export function PreguntaCancelarPedido({ onCancelar, onVolver, guardando, refVolver }: Readonly<{
  onCancelar: () => void
  onVolver: () => void
  guardando: boolean
  refVolver?: Ref<HTMLButtonElement>
}>) {
  return (
    <div className="flex flex-col gap-2" role="group" aria-label="Cancelar pedido">
      <p className="text-[15px] font-semibold text-hc-text">¿Cancelar este pedido? No se puede deshacer.</p>
      <button
        type="button"
        disabled={guardando}
        onClick={onCancelar}
        className={`${base} bg-hc-danger text-white disabled:opacity-40`}
      >
        {guardando ? 'Guardando…' : 'Sí, cancelar'}
      </button>
      <button
        type="button"
        disabled={guardando}
        onClick={onVolver}
        ref={refVolver}
        className={`${base} border border-hc-border bg-hc-surface text-hc-text disabled:opacity-40`}
      >
        No, volver
      </button>
    </div>
  )
}

/**
 * NP-18: cancelar un pedido pide confirmación. El primer toque solo abre la pregunta; «Sí, cancelar» llama a la
 * acción una sola vez y «No, volver» regresa. El foco va a «No, volver» al abrir y vuelve a «Cancelar pedido»
 * al cerrar. Quien la usa decide cuándo ofrecerla; el backend vuelve a exigir estado y rol.
 */
export default function ConfirmarCancelarPedido({ onCancelar, guardando }: Props) {
  const [confirmando, setConfirmando] = useState(false)
  const refAbrir = useRef<HTMLButtonElement>(null)
  const refVolver = useRef<HTMLButtonElement>(null)
  const estabaAbierta = useRef(false)

  useEffect(() => {
    if (confirmando) {
      estabaAbierta.current = true
      refVolver.current?.focus()
    } else if (estabaAbierta.current) {
      estabaAbierta.current = false
      refAbrir.current?.focus()
    }
  }, [confirmando])

  if (!confirmando) {
    return <BotonCancelarPedido onAbrir={() => setConfirmando(true)} guardando={guardando} refBoton={refAbrir} />
  }
  return (
    <PreguntaCancelarPedido
      onCancelar={onCancelar}
      onVolver={() => setConfirmando(false)}
      guardando={guardando}
      refVolver={refVolver}
    />
  )
}
