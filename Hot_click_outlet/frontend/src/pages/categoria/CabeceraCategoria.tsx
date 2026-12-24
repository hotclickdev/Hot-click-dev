import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { catSvgIcon } from '@/pages/catalogo/catalogoHelpers'
import type { CategoriaPublica } from '@/services/categoriaCatalogoService'
import type { IdentidadCategoria } from './categoriaIdentidad'

/**
 * Portada de la categoría: foto grande, franja del color de acento, título, frase y cantidades.
 * Derivada de la tarjeta de categoría (Figma `5:39`) y del encabezado de categoría (`43:1531`).
 * El acento llega por `--cat` (lo define la página según el tema).
 */
export default function CabeceraCategoria({ categoria, nombre, identidad }: {
  categoria: CategoriaPublica
  nombre: string
  identidad: IdentidadCategoria
}) {
  const { t } = useTranslation()
  const foto = identidad.foto ?? categoria.fotoUrl
  return (
    <header className="flex flex-col overflow-hidden rounded-[16px] border border-hc-n-200 bg-hc-n-0 md:flex-row-reverse">
      <div className="flex h-[180px] w-full shrink-0 items-center justify-center bg-hc-n-100 md:h-auto md:min-h-[240px] md:w-[46%] lg:min-h-[280px]">
        {foto ? (
          <ImagenLiviana
            src={foto}
            anchos={[480, 960, 1200]}
            sizes="(min-width: 1440px) 552px, (min-width: 768px) 46vw, 100vw"
            alt=""
            loading="eager"
            fetchPriority="high"
            className="size-full object-cover"
          />
        ) : (
          <svg width="72" height="72" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.4} aria-hidden="true" className="text-[color:var(--cat)]">
            {catSvgIcon(categoria.nombre)}
          </svg>
        )}
      </div>
      <div className="flex min-w-0 flex-1 flex-col justify-center gap-[10px] border-t-4 border-[color:var(--cat)] p-4 md:border-l-[6px] md:border-t-0 md:p-8">
        <h1 className="font-display text-[26px] font-bold leading-tight text-[color:var(--cat)] [overflow-wrap:anywhere] lg:text-[34px]">{nombre}</h1>
        <p className="max-w-[46ch] text-[14px] leading-[21px] text-hc-n-600 lg:text-[16px] lg:leading-6">{t(identidad.frase)}</p>
        <ul className="flex flex-wrap gap-2 pt-1 text-[13px] font-semibold leading-[normal] text-hc-n-900">
          <li className="rounded-full border border-hc-n-200 px-3 py-[6px]">{t('categoriaPagina.negocios', { count: categoria.totalNegocios })}</li>
          <li className="rounded-full border border-hc-n-200 px-3 py-[6px]">{t('categoriaPagina.productos', { count: categoria.productos })}</li>
        </ul>
      </div>
    </header>
  )
}
