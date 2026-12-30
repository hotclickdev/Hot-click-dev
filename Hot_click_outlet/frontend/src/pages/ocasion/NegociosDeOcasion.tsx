import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { AvatarNegocio } from '@/components/comprador/negocios/FilaNegocio'
import { rutaTienda } from '@/components/comprador/negocios/negociosPublicos'
import EncabezadoSeccion from '@/pages/home/compra/EncabezadoSeccion'
import { RetryBanner } from '@/components/ui/RetryBanner'
import type { OcasionNegocio } from '@/services/ocasionService'

/** Fila «Negocios con esta ocasión»: desplazable, sin contacto del vendedor (solo lleva a su tienda). */
export default function NegociosDeOcasion({ negocios, total, cargando, error, onReintentar }: {
  negocios: OcasionNegocio[]
  total: number
  cargando: boolean
  error: boolean
  onReintentar: () => void
}) {
  const { t } = useTranslation()
  if (error) return <RetryBanner message={t('ocasionPagina.errorNegocios')} onRetry={onReintentar} />
  if (cargando) {
    return (
      <div role="status" className="h-[68px] animate-pulse rounded-[14px] bg-hc-n-100">
        <span className="sr-only">{t('common.loading')}</span>
      </div>
    )
  }
  if (negocios.length === 0) return null
  return (
    <section aria-labelledby="negocios-ocasion" className="flex flex-col gap-[10px]">
      <EncabezadoSeccion
        id="negocios-ocasion"
        titulo={t('ocasionPagina.negociosTitulo')}
        nota={total > negocios.length ? t('ocasionPagina.negociosParcial', { visibles: negocios.length, total }) : undefined}
      />
      <ul className="relative -mx-4 flex gap-[10px] overflow-x-auto px-4 pb-1 [scrollbar-width:thin] lg:mx-0 lg:px-0">
        {negocios.map((n) => (
          <li key={n.slug} className="w-[248px] shrink-0">
            <Link to={rutaTienda(n)} className="flex h-full min-h-[68px] items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-3 py-[10px] hover:border-hc-blue-600">
              <AvatarNegocio negocio={{ nombre: n.nombre, logoUrl: n.logoUrl ?? '' }} tamano={44} />
              <span className="flex min-w-0 flex-1 flex-col gap-[3px] leading-[normal]">
                <span className="truncate text-[14px] font-semibold text-hc-n-900">{n.nombre}</span>
                <span className="truncate text-[12px] text-hc-n-600">
                  {[n.categoria, t('ocasionPagina.productos', { count: n.productos })].filter(Boolean).join(' · ')}
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
