import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import despachoEscanear from '@/assets/figma/pago/despacho-escanear.svg'

const MAX_GUIA = 100

type CampoGuiaCorreosProps = Readonly<{
  guia: string
  onGuia: (valor: string) => void
  /** Id del campo: debe ser único cuando hay varios en la misma pantalla (listado de pedidos). */
  id?: string
}>

/**
 * Número de guía de Correos CR al despachar (Figma `37:1780`): etiqueta, campo y ayuda. Es opcional: con guía el
 * backend guarda el seguimiento y le escribe al cliente; sin guía solo cambia el estado a ENVIADO.
 * Lo usan el detalle del plan Emprendedor y el compartido de PyME y Negocio Plus.
 */
export default function CampoGuiaCorreos({ guia, onGuia, id = 'guia-correos' }: CampoGuiaCorreosProps) {
  const { t } = useTranslation()
  return (
    <>
      <label htmlFor={id} className="text-[14px] font-semibold text-hc-n-900">{t('despacho.guiaTitulo')}</label>
      <div className="flex items-center gap-2 rounded-[10px] border-[1.5px] border-hc-blue-600 bg-hc-n-0 py-[10px] pl-3 pr-2">
        <input
          id={id}
          value={guia}
          onChange={(e) => onGuia(e.target.value.toUpperCase().replace(/\s/g, ''))}
          maxLength={MAX_GUIA}
          placeholder="RR123456789CR"
          autoComplete="off"
          className="hc-input-libre min-w-0 flex-1 bg-transparent font-mono text-[15px] font-medium text-hc-n-900 outline-none placeholder:text-hc-n-500"
        />
        <IconoFigma src={despachoEscanear} size={20} className="text-hc-blue-600" />
      </div>
      <p className="text-[12px] leading-4 text-hc-n-500">{t('despacho.guiaAyuda')}</p>
      {guia.trim() === '' ? (
        <p role="note" className="text-[12px] leading-4 text-hc-n-500">{t('despacho.guiaSinGuia')}</p>
      ) : null}
    </>
  )
}
