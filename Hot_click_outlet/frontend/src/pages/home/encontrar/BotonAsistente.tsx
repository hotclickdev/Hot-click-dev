import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import useChatStore from '@/store/chatStore'

/**
 * Botón fijo del asistente de HotClick en el encabezado (con `VITE_FF_ENCONTRAR_V3`). En móvil es solo el ícono
 * dentro de la barra del buscador; en PC lleva el texto, que es también su nombre accesible (WCAG 2.5.3). Siempre mide 44 px de alto como mínimo.
 */
export default function BotonAsistente({ conTexto = false }: { conTexto?: boolean }) {
  const { t } = useTranslation()
  const abrir = useChatStore((s) => s.open)
  return (
    <button
      type="button"
      onClick={() => abrir()}
      aria-label={conTexto ? undefined : t('encontrarV3.asistenteAria')}
      className={`hc-press flex min-h-11 shrink-0 items-center justify-center gap-2 bg-hc-blue-50 text-hc-blue-600 ${conTexto ? 'rounded-[12px] px-4 text-[13px] font-semibold leading-[normal]' : 'size-11 rounded-[12px]'}`}
    >
      <IconoFigma src={ICONOS_COMPRADOR.asistente} size={20} />
      {conTexto && <span>{t('encontrarV3.atajos.asistente')}</span>}
    </button>
  )
}
