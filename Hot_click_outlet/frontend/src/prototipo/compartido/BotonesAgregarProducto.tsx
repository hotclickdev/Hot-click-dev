import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { usePuede } from '@/utils/capacidades'

type Props = Readonly<{
  baseNuevo: string
  layout?: 'stack' | 'row'
}>

/**
 * Accesos directos a catálogo o personalizado (sin paso intermedio).
 */
export default function BotonesAgregarProducto({ baseNuevo, layout = 'stack' }: Props) {
  const { t } = useTranslation()
  const puedeEditar = usePuede('editar')
  if (!puedeEditar) return null
  const contenedor = layout === 'row' ? 'flex flex-col gap-2 sm:flex-row sm:flex-wrap' : 'flex flex-col gap-2'
  return (
    <div className={contenedor}>
      <Link
        to={`${baseNuevo}/catalogo`}
        className="flex min-h-11 w-full items-center justify-center rounded-[14px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-5 py-4 text-center text-[15px] font-bold text-white"
        data-mm="seller-agregar-producto-catalogo"
      >
        {t('admin.vendedor.catalogo.agregarCatalogo')}
      </Link>
      <Link
        to={`${baseNuevo}/personalizado`}
        className="flex min-h-11 w-full items-center justify-center rounded-[14px] bg-[var(--hc-n-900)] px-5 py-4 text-center text-[15px] font-bold text-white"
        data-mm="seller-agregar-producto-personalizado"
      >
        {t('admin.vendedor.catalogo.agregarPersonalizado')}
      </Link>
      <p className="text-center text-xs text-hc-muted">
        {t('admin.vendedor.catalogo.ayudaPersonalizado')}
      </p>
    </div>
  )
}
