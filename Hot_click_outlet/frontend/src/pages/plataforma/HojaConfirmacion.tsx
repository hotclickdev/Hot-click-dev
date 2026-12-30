import { useEffect, useRef } from 'react'
import { useFocusTrap } from '@/hooks/useFocusTrap'
import { manejadoresFondo } from './hojaFondo'
import { useTranslation } from 'react-i18next'
import { BOTON_PRIMARIO } from './piezas'

/**
 * Confirmación: hoja abajo en 390, modal en 1440. Foco inicial en Cancelar; Tab y Mayús+Tab dan la vuelta
 * dentro del diálogo, Esc lo cierra y el foco vuelve al botón que lo abrió. La CTA roja vive solo acá.
 */
export function HojaConfirmacion({ titulo, texto, cta, ocupado, onConfirmar, onCancelar }: {
  titulo: string; texto: string; cta: string; ocupado: boolean; onConfirmar: () => void; onCancelar: () => void
}) {
  const dialogo = useRef<HTMLDivElement>(null)
  const cancelar = useRef<HTMLButtonElement>(null)
  // Va antes del foco inicial: guarda el disparador como el elemento al que vuelve el foco al cerrar.
  useFocusTrap(dialogo, true, 'ninguno')
  useEffect(() => { cancelar.current?.focus() }, [])
  const { alTeclear, alClicFondo } = manejadoresFondo(onCancelar)
  const { t } = useTranslation()
  // S-048: z-[70] queda encima del aviso de cookies (z-[65]), como las otras hojas; el aviso sigue ahí al cerrar.
  return (
    <div className="fixed inset-0 z-[70] flex items-end justify-center bg-(--hc-overlay) md:items-center" role="presentation" onClick={alClicFondo}>
      <div ref={dialogo} role="dialog" aria-modal="true" aria-labelledby="hoja-titulo" onKeyDown={alTeclear} className="flex w-full max-w-[440px] flex-col gap-3 rounded-t-[16px] bg-hc-surface p-5 md:rounded-[16px]">
        <h2 id="hoja-titulo" className="font-display text-[18px] font-bold text-hc-n-900">{titulo}</h2>
        <p className="text-sm text-hc-n-900">{texto}</p>
        <button type="button" className={BOTON_PRIMARIO} disabled={ocupado} onClick={onConfirmar}>{cta}</button>
        <button ref={cancelar} type="button" className="inline-flex h-12 items-center justify-center rounded-[12px] border border-hc-blue-600 px-4 text-[15px] font-semibold text-hc-blue-600 focus-visible:outline focus-visible:outline-2 focus-visible:outline-hc-blue-600" onClick={onCancelar}>{t('reembolsoAdminUi.cancelar')}</button>
      </div>
    </div>
  )
}
