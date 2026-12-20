import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import IconoFigma from '@/components/comprador/IconoFigma'
import directorioChevron from '@/assets/figma/tienda/directorio-chevron.svg'
import { inicialesNegocio } from '@/pages/tienda/tiendaHelpers'
import InsigniaPlan from '@/components/comprador/negocios/InsigniaPlan'
import type { PlanPublico } from '@/services/negocioService'
import type { NegocioDirectorio } from './directorioHelpers'

/** Fondos de las iniciales (azul 900, rojo y verde del Figma `29:1159`; tonos con texto blanco >= 4,5:1 en ambos modos). */
const FONDOS_INICIALES = ['var(--hc-blue-900)', 'var(--hc-primary-boton)', 'var(--hc-success-solid)']

/** Logo del negocio con recorte seguro; si no hay o falla la carga, quedan las iniciales. */
function LogoNegocio({ nombre, logoUrl, indice }: { nombre: string; logoUrl?: string; indice: number }) {
  const [falla, setFalla] = useState(false)
  const base = 'hc-zoom flex size-12 shrink-0 items-center justify-center overflow-hidden rounded-[14px]'
  if (logoUrl && !falla) {
    return (
      <span aria-hidden="true" className={`${base} bg-hc-n-100`}>
        <ImagenLiviana src={logoUrl} anchos={[96, 144]} sizes="48px" alt="" width={48} height={48} referrerPolicy="no-referrer" onError={() => setFalla(true)} className="size-full object-cover" />
      </span>
    )
  }
  return (
    <span aria-hidden="true" className={`${base} font-display text-base font-extrabold leading-[normal] text-white`} style={{ backgroundColor: FONDOS_INICIALES[indice % FONDOS_INICIALES.length] }}>
      {inicialesNegocio(nombre)}
    </span>
  )
}

/** Tarjeta de negocio del directorio: logo o iniciales, nombre, plan, rubro · ciudad y "Ver tienda". Sin fotos de productos ni conteo (pedido del dueño). */
export default function NegocioCard({ negocio, indice, plan, logoUrl }: { negocio: NegocioDirectorio; indice: number; plan?: PlanPublico; logoUrl?: string }) {
  const { t } = useTranslation()
  const ruta = `/tienda/${negocio.slug}`
  const subtitulo = [negocio.rubro, negocio.ciudad].filter(Boolean).join(' · ')
  return (
    <article className="hc-reveal hc-lift flex flex-col gap-3 rounded-2xl border border-hc-n-200 bg-hc-n-0 p-[14px]">
      <Link to={ruta} className="flex items-center gap-3" aria-label={t('emprendimientos.verTiendaAria', { nombre: negocio.nombre })}>
        <LogoNegocio nombre={negocio.nombre} logoUrl={logoUrl} indice={indice} />
        <span className="flex min-w-0 flex-1 flex-col gap-[2px] leading-[normal]">
          <span className="flex min-w-0 items-center gap-[6px]">
            <span className="truncate font-display text-base font-bold leading-[normal] text-hc-n-900">{negocio.nombre}</span>
            {plan && <InsigniaPlan plan={plan} />}
          </span>
          {subtitulo && <span className="truncate text-xs leading-[normal] text-hc-n-600">{subtitulo}</span>}
        </span>
        <IconoFigma src={directorioChevron} size={18} className="hc-flecha text-hc-n-400" />
      </Link>
      <div className="flex items-center justify-end text-[13px] font-semibold leading-[normal]">
        <Link to={ruta} className="hc-subraya text-hc-blue-600">{t('emprendimientos.verTienda')}</Link>
      </div>
    </article>
  )
}
