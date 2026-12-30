import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import { useFocusTrap } from '@/hooks/useFocusTrap'
import { bloquearBody, liberarBody } from '@/components/ui/modalApilado'
import { prefiereMenosMovimiento } from '@/utils/movimiento'
import { VELO_HOJA } from '@/components/ui/sistema/estilosHoja'

type HojaInferiorProps = {
  abierta: boolean
  onCerrar: () => void
  titulo: ReactNode
  children: ReactNode
  className?: string
  /** El cupón de bienvenida deja ver la página actual. El resto usa el velo n/900. */
  dejarVerPagina?: boolean
}

/**
 * Hoja inferior del comprador (Figma `45:1612`, `26:888`): velo semitransparente `--hc-overlay`,
 * esquinas de 22 px y agarradera de 40 × 4. Con `dejarVerPagina` el velo
 * no tapa inicio, productos ni el resto de la pantalla abierta.
 */
export default function HojaInferior({ abierta, onCerrar, titulo, children, className = '', dejarVerPagina = false }: HojaInferiorProps) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const hojaRef = useRef<HTMLDivElement>(null)
  // Teclado: el foco entra en la hoja, Tab no sale de ella y al cerrar vuelve a quien la abrió.
  useFocusTrap(hojaRef, abierta, 'contenedor')

  useEffect(() => {
    if (!abierta) return undefined
    const alTeclear = (e: KeyboardEvent) => { if (e.key === 'Escape') onCerrar() }
    // Bloqueo compartido con ModalClasico: el body se libera solo con la última pieza abierta.
    bloquearBody()
    globalThis.addEventListener('keydown', alTeclear)
    return () => {
      liberarBody()
      globalThis.removeEventListener('keydown', alTeclear)
    }
  }, [abierta, onCerrar])

  // Salida animada: la hoja sigue montada 240 ms deslizándose hacia abajo. Las acciones no esperan: `onCerrar` ya corrió.
  const [montada, setMontada] = useState(abierta)
  const [saliendo, setSaliendo] = useState(false)
  if (abierta && (!montada || saliendo)) { setMontada(true); setSaliendo(false) }
  if (!abierta && montada && !saliendo) {
    if (prefiereMenosMovimiento()) setMontada(false)
    else setSaliendo(true)
  }
  useEffect(() => {
    if (!saliendo) return undefined
    const id = window.setTimeout(() => { setMontada(false); setSaliendo(false) }, 240)
    return () => window.clearTimeout(id)
  }, [saliendo])

  if (!montada) return null

  return createPortal(
    <div className="fixed inset-0 z-[70] flex items-end justify-center">
      <button
        type="button"
        aria-label={t('comprador.hoja.cerrar')}
        onClick={onCerrar}
        className={`${saliendo ? 'hc-velo-sale' : 'hc-hoja-velo'} absolute inset-0 ${dejarVerPagina ? 'bg-transparent' : VELO_HOJA}`}
      />
      <div
        ref={hojaRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={idTitulo}
        tabIndex={-1}
        className={`${saliendo ? 'hc-hoja-sale' : 'hc-hoja-panel'} relative flex max-h-[92vh] supports-[height:1dvh]:max-h-[92dvh] w-full max-w-[480px] flex-col gap-[14px] overflow-y-auto rounded-t-[22px] bg-hc-n-0 px-4 pb-[calc(28px+env(safe-area-inset-bottom,0px))] pt-[10px] outline-none ${className}`}
      >
        <span aria-hidden="true" className="mx-auto h-1 w-10 shrink-0 rounded-[2px] bg-hc-n-200" />
        <div id={idTitulo}>{titulo}</div>
        {children}
      </div>
    </div>,
    document.body,
  )
}
