import { useTranslation } from 'react-i18next'
import { Campo } from './ui'
import FilaChips from '@/prototipo/emprendedor/ui/FilaChips'
import CamposPersonalizadoProducto from './CamposPersonalizadoProducto'
import ChipsBodegaProducto from './ChipsBodegaProducto'
import ChipsCategoriaVendedor from './ChipsCategoriaVendedor'
import StepperNumero from './motion/StepperNumero'
import ZonaFotoProducto from './ZonaFotoProducto'
import AvisoVentaBajoCosto from './AvisoVentaBajoCosto'
import { PRECIO_MAX, errorPrecioProducto, errorStockProducto } from '@/utils/limitesProducto'
import type { ModoPrecioPersonalizado } from './personalizadoProductoHelpers'

const ESTADOS = ['Publicado', 'Pausado'] as const

type Props = Readonly<{
  idPaso: string | undefined
  personalizado: boolean
  editar: boolean
  idPrefijo: string
  nombre: string
  onNombreChange: (v: string) => void
  compra: string
  onCompraChange: (v: string) => void
  venta: string
  onVentaChange: (v: string) => void
  descripcion: string
  onDescripcionChange: (v: string) => void
  stock: string
  onStockChange: (v: string) => void
  categoriaId: string
  onCategoriaChange: (id: string, nombre: string) => void
  estado: string
  onEstadoChange: (v: string) => void
  instrucciones: string
  onInstruccionesChange: (v: string) => void
  modoPrecio: ModoPrecioPersonalizado
  onModoChange: (v: ModoPrecioPersonalizado) => void
  precioMin: string
  onPrecioMinChange: (v: string) => void
  precioMax: string
  onPrecioMaxChange: (v: string) => void
  imagenUrl: string
  onImagenChange: (v: string) => void
  /** Bodega del stock; sin `onBodegaChange` no se muestra (dato oculto para el equipo). */
  bodegaId?: string
  onBodegaChange?: (id: string) => void
  ocultaCostos?: boolean
  ocultaExistencias?: boolean
  errorSubmit: string | null
}>

/**
 * Contenido de cada paso del wizard de producto (crear / editar).
 */
export default function PasosProductoVendedor({
  idPaso,
  personalizado,
  editar,
  idPrefijo,
  nombre,
  onNombreChange,
  compra,
  onCompraChange,
  venta,
  onVentaChange,
  descripcion,
  onDescripcionChange,
  stock,
  onStockChange,
  categoriaId,
  onCategoriaChange,
  estado,
  onEstadoChange,
  instrucciones,
  onInstruccionesChange,
  modoPrecio,
  onModoChange,
  precioMin,
  onPrecioMinChange,
  precioMax,
  onPrecioMaxChange,
  imagenUrl,
  onImagenChange,
  bodegaId = '',
  onBodegaChange,
  ocultaCostos = false,
  ocultaExistencias = false,
  errorSubmit,
}: Props) {
  const { t } = useTranslation()
  const errorStock = errorStockProducto(stock)
  return (
    <>
      {idPaso === 'foto' ? (
        <ZonaFotoProducto imagenUrl={imagenUrl} onImagenChange={onImagenChange} bordeDiscontinuo />
      ) : null}
      {idPaso === 'identidad' ? (
        <>
          <Campo
            etiqueta="Nombre del producto"
            value={nombre}
            onChange={onNombreChange}
            placeholder={editar ? undefined : 'Ej: Camiseta Oversize Negra'}
            estado={nombre.trim() ? 'ok' : 'idle'}
            clearable
          />
          <div>
            <p className="mb-2 text-xs font-medium text-hc-muted">{t('admin.vendedor.producto.categoria')}</p>
            <ChipsCategoriaVendedor categoriaId={categoriaId} onChange={onCategoriaChange} />
          </div>
        </>
      ) : null}
      {idPaso === 'precios' ? (
        <div className="flex flex-col gap-3">
          {ocultaCostos ? null : (
            <StepperNumero
              etiqueta="Precio de compra"
              value={compra}
              onChange={onCompraChange}
              maximo={PRECIO_MAX}
              placeholder={editar ? undefined : '₡ 0'}
              errorMensaje={errorPrecioProducto('precio de compra', compra)}
            />
          )}
          <StepperNumero
            etiqueta="Precio de venta"
            value={venta}
            onChange={onVentaChange}
            maximo={PRECIO_MAX}
            placeholder={editar ? undefined : '₡ 0'}
            errorMensaje={errorPrecioProducto('precio de venta', venta)}
          />
          {ocultaCostos ? null : <AvisoVentaBajoCosto compra={compra} venta={venta} />}
        </div>
      ) : null}
      {idPaso === 'cobro' ? (
        <CamposPersonalizadoProducto
          idPrefijo={idPrefijo}
          instrucciones={instrucciones}
          onInstruccionesChange={onInstruccionesChange}
          modoPrecio={modoPrecio}
          onModoChange={onModoChange}
          precioMin={precioMin}
          onPrecioMinChange={onPrecioMinChange}
          precioMax={precioMax}
          onPrecioMaxChange={onPrecioMaxChange}
          compra={compra}
          onCompraChange={onCompraChange}
          ocultaCostos={ocultaCostos}
          venta={venta}
          onVentaChange={onVentaChange}
        />
      ) : null}
      {idPaso === 'detalle' ? (
        <>
          <Campo
            etiqueta="Descripción"
            value={descripcion}
            onChange={onDescripcionChange}
            placeholder={editar ? undefined : 'Ej: Auriculares con estuche de carga…'}
            clearable
          />
          {!personalizado && ocultaExistencias ? null : !personalizado ? (
            <Campo
              etiqueta="Stock disponible"
              value={stock}
              onChange={onStockChange}
              type="number"
              inputMode="numeric"
              placeholder={editar ? undefined : 'Ej: 10'}
              estado={errorStock ? 'error' : stock.trim() ? 'ok' : 'idle'}
              errorMensaje={errorStock}
            />
          ) : (
            !editar ? (
              <p className="text-sm text-hc-muted">
                En productos personalizados el stock se gestiona al cotizar cada encargo.
              </p>
            ) : null
          )}
          {!personalizado && onBodegaChange ? (
            <ChipsBodegaProducto bodegaId={bodegaId} onChange={onBodegaChange} conservar={editar} />
          ) : null}
        </>
      ) : null}
      {idPaso === 'estado' ? (
        <div>
          <p className="mb-2 text-xs font-medium text-hc-muted">Estado</p>
          <FilaChips valor={estado} opciones={ESTADOS} onChange={onEstadoChange} />
        </div>
      ) : null}
      {errorSubmit ? <p role="alert" className="text-sm text-hc-danger">{errorSubmit}</p> : null}
    </>
  )
}
