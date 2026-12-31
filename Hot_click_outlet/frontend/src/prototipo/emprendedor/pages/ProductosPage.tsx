import { useTranslation } from 'react-i18next'
import ProductosListaVista from '@/prototipo/compartido/ProductosListaVista'
import { aProductoListaItem } from '@/prototipo/compartido/productosListaHelpers'
import { RUTA_EMPRENDEDOR } from '../constants'
import { useCatalogoEmprendedor } from '../hooks/useCatalogoEmprendedor'
import { useCuentaVendedor } from '../hooks/useCuentaVendedor'
import AvisoFaltaUbicacion from '../ui/AvisoFaltaUbicacion'

/**
 * Mis Productos — chrome Emp + vista compartida.
 */
export default function ProductosPage() {
  const { t } = useTranslation()
  const { productos, cargando, error } = useCatalogoEmprendedor()
  const { tienda } = useCuentaVendedor()

  return (
    <ProductosListaVista
      productos={productos.map(aProductoListaItem)}
      cargando={cargando}
      error={error}
      baseNuevo={`${RUTA_EMPRENDEDOR}/productos/nuevo`}
      hrefProducto={(id) => `${RUTA_EMPRENDEDOR}/productos/${id}/editar`}
      variante="emp"
      mensajeVacio={t('admin.vendedor.catalogo.vacioMensajeEmprendedor')}
      encabezado={(
        <>
          <header>
            <h1 className="font-display text-[22px] font-bold md:text-[28px]">{t('admin.vendedor.catalogo.titulo')}</h1>
            {tienda && <p className="text-xs text-hc-muted md:hidden">{tienda}</p>}
          </header>
          <AvisoFaltaUbicacion />
        </>
      )}
    />
  )
}
