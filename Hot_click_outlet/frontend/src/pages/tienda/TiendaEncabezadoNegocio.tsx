import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import { ICONOS_TIENDA } from './iconosTienda'
import { contactoVisible, inicialesNegocio, mesAnioCorto, ubicacionCorta, urlInstagram } from './tiendaHelpers'
import { useCompartirTienda } from './useCompartirTienda'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

const CLASE_ACCION = 'hc-press flex min-h-11 flex-1 items-center justify-center gap-[6px] rounded-[11px] px-3 py-[11px] text-[13px] font-semibold leading-[normal] lg:flex-none lg:gap-2 lg:rounded-[12px] lg:px-4 lg:text-sm'
export const CLASE_ACCION_SECUNDARIA = `${CLASE_ACCION} border border-[var(--t-border)] bg-[var(--t-surface)] text-hc-n-900`

function Dato({ icono, children }: { icono: string; children: ReactNode }) {
  return (
    <span className="flex min-w-0 items-center gap-[5px] text-xs leading-[normal] text-hc-n-600 wrap-anywhere lg:text-[13px]">
      <IconoFigma src={icono} size={14} className="lg:!size-[15px]" />
      {children}
    </span>
  )
}

function Logo({ nombre, logoUrl }: { nombre: string; logoUrl?: string | null }) {
  const { t } = useTranslation()
  const base = 'hc-logo-entra absolute left-0 top-[-34px] flex size-[76px] items-center justify-center overflow-hidden rounded-[21.28px] border-[3px] border-[var(--t-surface)] lg:top-[-50px] lg:size-[120px] lg:rounded-[32px] lg:border-4'
  if (logoUrl) {
    return (
      <div className={`${base} bg-[var(--t-surface)] ring-1 ring-[var(--t-border)]`}>
        <ImagenLiviana src={logoUrl} anchos={[160, 240]} sizes="(min-width: 1024px) 120px, 76px" conTransparencia loading="eager" alt={t('tienda.logoDe', { nombre })} className="size-full object-contain p-2" />
      </div>
    )
  }
  return (
    <div className={base} style={{ backgroundColor: 'var(--t-secondary)' }} role="img" aria-label={t('tienda.logoDe', { nombre })}>
      <span className="font-display text-[27.36px] font-extrabold leading-[normal] text-[var(--t-secondary-texto)] lg:text-[42px]">
        {inicialesNegocio(nombre)}
      </span>
    </div>
  )
}

const CLASE_NORMAL = 'bg-[var(--t-surface)] lg:border-b lg:border-[var(--t-border)]'
/** Con el color secundario propio del negocio: fondo y borde suaves de ese color. */
const CLASE_SUAVE = 'bg-[color-mix(in_srgb,var(--t-secondary)_7%,var(--t-surface))] lg:border-b lg:border-[color-mix(in_srgb,var(--t-secondary)_30%,var(--t-border))]'

/**
 * Encabezado del negocio (Figma `29:934` móvil, `29:2357` escritorio): logo flotante sobre la portada,
 * nombre, descripción corta, datos, sello de factura electrónica y acciones.
 * Boceto 13 (demo-0410): WhatsApp, Instagram y Compartir son secundarios (borde, 44 px); la única CTA roja
 * de la tienda es «Ver pedido» (`TiendaBarraPedido`).
 * WhatsApp e Instagram solo aparecen si el plan lo permite (PYME / NEGOCIO_PLUS); en EMPRENDEDOR queda Compartir.
 */
export default function TiendaEncabezadoNegocio({ empresa, nombre, suave = false }: { empresa: EmpresaTiendaPublica | null; nombre: string; suave?: boolean }) {
  const { t } = useTranslation()
  const compartir = useCompartirTienda(nombre)
  // WhatsApp e Instagram solo con plan PYME o NEGOCIO_PLUS (contactoDirecto del backend).
  const { whatsapp, instagram } = contactoVisible(empresa)
  const ubicacion = ubicacionCorta(empresa?.retiro)
  const desde = mesAnioCorto(empresa?.enHotclickDesde)
  const textoWhatsapp = encodeURIComponent(t('tienda.waTexto', { nombre }))

  return (
    <section className={suave ? CLASE_SUAVE : CLASE_NORMAL}>
      <div className="mx-auto flex max-w-[1232px] flex-col gap-[10px] px-4 pb-[18px] lg:flex-row lg:items-end lg:gap-6 lg:pb-6">
        <div className="relative h-11 w-full lg:h-[70px] lg:w-[120px] lg:shrink-0">
          <Logo nombre={nombre} logoUrl={empresa?.logoUrl} />
        </div>

        <div className="flex min-w-0 flex-col gap-[10px] lg:flex-1 lg:gap-2 lg:pt-4">
          <h1 className="hc-reveal hc-v-enfoca font-display text-[22px] font-bold leading-7 text-hc-n-900 wrap-anywhere lg:text-[30px] lg:leading-[normal]">{nombre}</h1>
          {empresa?.tagline && (
            <p className="text-sm leading-5 text-hc-n-600 wrap-anywhere lg:text-[15px] lg:leading-[18px]">{empresa.tagline}</p>
          )}
          <div className="flex flex-wrap items-center gap-2 lg:gap-4">
            {empresa?.categoriaNegocio && <Dato icono={ICONOS_TIENDA.metaCategoria}>{empresa.categoriaNegocio}</Dato>}
            {ubicacion && <Dato icono={ICONOS_TIENDA.comoRetiro}>{ubicacion}</Dato>}
            {desde && <Dato icono={ICONOS_TIENDA.metaCalendario}>{t('tienda.enHotclickDesde', { fecha: desde })}</Dato>}
            {empresa?.zonaEnvio && <Dato icono={ICONOS_TIENDA.metaEnvio}>{t('tienda.enviosA', { zona: empresa.zonaEnvio })}</Dato>}
          </div>
          {empresa?.facturaElectronica && (
            <span className="flex min-h-7 w-fit items-center gap-2 rounded-full bg-hc-success-bg py-[6px] pl-[10px] pr-[14px] text-xs font-semibold leading-[normal] text-hc-success-text">
              <IconoFigma src={ICONOS_TIENDA.selloFactura} size={15} />
              {t('tienda.factura')}
            </span>
          )}
        </div>

        <div className="flex items-center gap-2 lg:gap-[10px]">
          {whatsapp && (
            <a
              href={`https://wa.me/${whatsapp}?text=${textoWhatsapp}`}
              target="_blank"
              rel="noopener noreferrer"
              className={CLASE_ACCION_SECUNDARIA}
            >
              <IconoFigma src={ICONOS_TIENDA.accionWhatsapp} size={16} className="lg:!size-[18px]" />
              WhatsApp
            </a>
          )}
          {instagram && (
            <a href={urlInstagram(instagram)} target="_blank" rel="noopener noreferrer" className={CLASE_ACCION_SECUNDARIA}>
              <IconoFigma src={ICONOS_TIENDA.accionInstagram} size={16} className="lg:!size-[18px]" />
              Instagram
            </a>
          )}
          <button type="button" onClick={compartir} className={CLASE_ACCION_SECUNDARIA}>
            <IconoFigma src={ICONOS_TIENDA.accionCompartir} size={16} className="lg:!size-[18px]" />
            {t('tienda.compartir')}
          </button>
        </div>
      </div>
    </section>
  )
}
