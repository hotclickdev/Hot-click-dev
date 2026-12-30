import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { AvatarNegocio } from '@/components/comprador/negocios/FilaNegocio'
import { rutaTienda } from '@/components/comprador/negocios/negociosPublicos'
import type { NegocioDeCategoria } from '@/services/categoriaCatalogoService'

/**
 * Fila «Negocios de esta categoría»: mismas tarjetas que «Negocios que coinciden» (Figma `28:839`),
 * desplazable en todos los anchos. Sin contacto del vendedor: solo lleva a su tienda.
 */
export default function NegociosDeCategoria({ negocios, total }: { negocios: NegocioDeCategoria[]; total: number }) {
  const { t, i18n } = useTranslation()
  if (negocios.length === 0) return null
  const nota = new Intl.NumberFormat(i18n.resolvedLanguage ?? 'es', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

  return (
    <section aria-labelledby="negocios-categoria" className="flex flex-col gap-[10px]">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <h2 id="negocios-categoria" className="font-display text-[17px] font-bold leading-[normal] text-hc-n-900">{t('categoriaPagina.negociosTitulo')}</h2>
        {total > negocios.length && (
          <p className="text-[13px] leading-[normal] text-hc-n-600">{t('categoriaPagina.negociosParcial', { visibles: negocios.length, total })}</p>
        )}
      </div>
      {/* `relative` ancla los textos sr-only: sin eso el `overflow` no los recorta y ensanchan la página. */}
      <ul className="relative -mx-4 flex gap-[10px] overflow-x-auto px-4 pb-1 [scrollbar-width:thin] lg:mx-0 lg:px-0">
        {negocios.map((n) => (
          <li key={n.slug} className="w-[248px] shrink-0">
            <Link
              to={rutaTienda(n)}
              className="flex h-full min-h-[68px] items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-3 py-[10px] hover:border-[color:var(--cat)]"
            >
              <AvatarNegocio negocio={n} tamano={44} />
              <span className="flex min-w-0 flex-1 flex-col gap-[3px] leading-[normal]">
                <span className="truncate text-[14px] font-semibold text-hc-n-900">{n.nombre}</span>
                <span className="truncate text-[12px] text-hc-n-600">
                  {[n.provincia, t('categoriaPagina.productos', { count: n.productos })].filter(Boolean).join(' · ')}
                </span>
                {n.calificacion !== null && (
                  <span className="text-[12px] font-semibold text-hc-n-900">
                    <span aria-hidden="true"><span className="text-[color:var(--cat)]">★</span> {nota.format(n.calificacion)} ({n.resenas})</span>
                    <span className="sr-only">{t('categoriaPagina.calificacion', { nota: nota.format(n.calificacion), count: n.resenas })}</span>
                  </span>
                )}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
