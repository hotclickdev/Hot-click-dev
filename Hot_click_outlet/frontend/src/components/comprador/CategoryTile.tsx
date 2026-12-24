import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

type CategoryTileProps = {
  nombre: string
  cantidad: number
  fotoUrl?: string | null
  to: string
  className?: string
}

/** Categoría con foto representativa y cantidad real de productos (Figma `5:39`). */
export default function CategoryTile({ nombre, cantidad, fotoUrl, to, className = '' }: CategoryTileProps) {
  const { t } = useTranslation()
  return (
    <Link to={to} className={`hc-reveal hc-v-centro hc-lift flex flex-col items-start gap-2 ${className}`}>
      <span className="hc-zoom flex h-[112px] w-full items-center justify-center overflow-hidden rounded-[14px] bg-hc-blue-50">
        {fotoUrl
          ? <ImagenLiviana src={fotoUrl} anchos={[240, 360, 480]} sizes="(min-width: 1024px) 220px, 50vw" alt="" className="size-full object-cover" />
          : <img src="/brand/hotclick-isotipo.png" alt="" className="h-2/5 object-contain" />}
      </span>
      <span className="flex flex-col items-start">
        <span className="font-display text-[14px] font-semibold leading-[normal] text-hc-n-900">{nombre}</span>
        <span className="text-[12px] leading-[normal] text-hc-n-600">{t('comprador.categoria.productos', { count: cantidad })}</span>
      </span>
    </Link>
  )
}
