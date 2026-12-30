import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from './IconoFigma'
import { ICONOS_COMPRADOR } from './iconosComprador'
import { RUTA_VENDE } from './header/useHeaderComprador'
import { abrirAccesibilidad } from '@/components/ui/accessibility/abrirAccesibilidadApi'
import { abrirPreferenciasCookies } from '@/components/ui/cookies/preferenciasCookiesApi'
import { enlacesFooter } from './blogEnMenu'
import { useArticulosBlogPublicados } from './useArticulosBlogPublicados'

/**
 * Accesos que abren una hoja, no una página (Figma `51:2590`, nota E: "desde el pie"). Ningún frame
 * del pie los dibuja: van como texto de la misma línea legal, sin ícono ni estilo nuevo. En móvil
 * pasan a una segunda línea para que ningún nombre se parta.
 */
const ACCIONES: ReadonlyArray<{ clave: string; abrir: () => void }> = [
  { clave: 'preferenciasCookies', abrir: abrirPreferenciasCookies },
  { clave: 'idiomaAccesibilidad', abrir: abrirAccesibilidad },
]

function BannerVendedor() {
  const { t } = useTranslation()
  return (
    <a
      href={RUTA_VENDE}
      className="flex flex-col gap-[2px] bg-hc-blue-900 p-4 lg:flex-row lg:items-center lg:justify-between lg:px-8 lg:py-[22px] xl:px-[max(120px,calc((100%_-_1200px)/2))]"
    >
      <span className="flex flex-col gap-[2px] whitespace-nowrap">
        <span className="text-[12px] leading-[14px] text-hc-blue-100 lg:text-[13px] lg:leading-[15px]">{t('comprador.footer.bannerPregunta')}</span>
        <span className="flex items-center gap-1 font-display text-[15px] font-semibold leading-[19px] text-hc-n-0 lg:text-[18px] lg:leading-[23px]">
          <span className="lg:hidden">{t('comprador.footer.bannerTitulo')}</span>
          <span className="hidden lg:inline">{t('comprador.footer.bannerTituloDesktop')}</span>
          <IconoFigma src={ICONOS_COMPRADOR.bannerFlecha} size={16} className="lg:hidden" />
        </span>
      </span>
      <span className="hidden shrink-0 items-center gap-1 rounded-[10px] border border-hc-n-0 px-4 py-[10px] text-[14px] font-semibold text-hc-n-0 lg:flex">
        {t('comprador.footer.bannerCta')}
        <IconoFigma src={ICONOS_COMPRADOR.bannerFlecha} size={16} />
      </span>
    </a>
  )
}

/** En móvil cada acceso es un objetivo de 44 × 44 y separa el espacio; en PC, la línea con puntos de Figma. */
const CLASE_ACCESO = 'inline-flex min-h-11 min-w-11 items-center hover:text-hc-n-900 lg:inline lg:min-h-0 lg:min-w-0'
const SEPARADOR = <span aria-hidden="true" className="hidden lg:inline"> · </span>

function EnlacesLegales() {
  const { t } = useTranslation()
  const enlaces = enlacesFooter(useArticulosBlogPublicados())
  return (
    <div className="text-[12px] leading-[18px] text-hc-n-600 lg:text-[13px] lg:leading-[15px]">
      <span className="flex flex-wrap gap-x-4 lg:inline">
      {enlaces.map((enlace, indice) => (
        <span key={enlace.clave}>
          {indice > 0 && SEPARADOR}
          <Link to={enlace.to} className={CLASE_ACCESO}>{t(`comprador.footer.${enlace.clave}`)}</Link>
        </span>
      ))}
      </span>
      {SEPARADOR}
      <span className="flex flex-wrap gap-x-4 lg:inline">
        {ACCIONES.map((accion, indice) => (
          <span key={accion.clave} className="whitespace-nowrap">
            {indice > 0 && SEPARADOR}
            <button type="button" onClick={accion.abrir} className={CLASE_ACCESO}>
              {t(`comprador.footer.${accion.clave}`)}
            </button>
          </span>
        ))}
      </span>
    </div>
  )
}

/** Banner "Vendé en HotClick" + footer legal (Figma `7:349`/`7:355` y `9:550`/`9:559`). */
export default function FooterComprador() {
  const { t } = useTranslation()
  return (
    <footer aria-label={t('comprador.footer.aria')} className="mt-auto leading-[normal]">
      <BannerVendedor />
      <div className="flex flex-col gap-[6px] bg-hc-n-100 px-4 pb-[18px] pt-4 lg:flex-row lg:items-start lg:justify-between lg:px-8 lg:pb-6 lg:pt-5 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
        <EnlacesLegales />
        <p className="whitespace-nowrap text-[11px] leading-[13px] text-hc-n-600 lg:text-[12px] lg:leading-[14px]">
          {t('comprador.footer.derechos', { anio: new Date().getFullYear() })}
        </p>
      </div>
    </footer>
  )
}
