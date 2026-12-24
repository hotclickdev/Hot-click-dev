import { useTranslation } from 'react-i18next'
import { Campo } from './ui'
import FilaChips from '@/prototipo/emprendedor/ui/FilaChips'
import CamposPersonalizadoProducto from './CamposPersonalizadoProducto'
import ChipsBodegaProducto from './ChipsBodegaProducto'
import ChipsCategoriaVendedor from './ChipsCategoriaVendedor'
import StepperNumero from './motion/StepperNumero'
import ZonaFotoProducto from './ZonaFotoProducto'
import AvisoVentaBajoCosto from './AvisoVentaBajoCosto'
import AutocompletarIAPanel from './AutocompletarIAPanel'
import type { ModoPrecioPersonalizado } from './personalizadoProductoHelpers'

function SugeridoIA() {
  const { t } = useTranslation()
  return <p className="-mt-1 text-xs font-medium text-hc-accent">{t('productoAutocompletar.marca')}</p>
}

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
  /** Solo en alta: bodega del stock (en edición no se mueve). */
  bodegaId?: string
  onBodegaChange?: (id: string) => void
  errorSubmit: string | null
  /** «Completar con IA» (opcional; solo alta con la bandera encendida). */
  autocompletar?: Readonly<{
    archivo: File | null
    onArchivoElegido: (f: File) => void
    onRellenar: (patch: Partial<Record<'nombre' | 'descripcion', string>>) => void
    sugeridos: Readonly<{ nombre: boolean; descripcion: boolean }>
  }>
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
  errorSubmit,
  autocompletar,
}: Props) {
  const { t } = useTranslation()
  return (
    <>
      {idPaso === 'foto' ? (
        <ZonaFotoProducto imagenUrl={imagenUrl}
          onImagenChange={onImagenChange}
          onArchivoElegido={autocompletar?.onArchivoElegido}
          bordeDiscontinuo
        />
      ) : null}
      {idPaso === 'identidad' ? (
        <>
          {autocompletar ? (
            <AutocompletarIAPanel
              archivo={autocompletar.archivo}
              venta={venta}
              actual={{ nombre, descripcion }}
              onRellenar={autocompletar.onRellenar}
            />
          ) : null}
          <Campo
            etiqueta="Nombre del producto"
            value={nombre}
            onChange={onNombreChange}
            placeholder={editar ? undefined : 'Ej: Camiseta Oversize Negra'}
            estado={nombre.trim() ? 'ok' : 'idle'}
            clearable
          />
          {autocompletar?.sugeridos.nombre ? <SugeridoIA /> : null}
          <div>
            <p className="mb-2 text-xs font-medium text-hc-muted">{t('admin.vendedor.producto.categoria')}</p>
            <ChipsCategoriaVendedor categoriaId={categoriaId} onChange={onCategoriaChange} />
          </div>
        </>
      ) : null}
      {idPaso === 'precios' ? (
        <div className="flex flex-col gap-3">
          <StepperNumero
            etiqueta="Precio de compra"
            value={compra}
            onChange={onCompraChange}
            placeholder={editar ? undefined : '₡ 0'}
          />
          <StepperNumero
            etiqueta="Precio de venta"
            value={venta}
            onChange={onVentaChange}
            placeholder={editar ? undefined : '₡ 0'}
          />
          <AvisoVentaBajoCosto compra={compra} venta={venta} />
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
          {autocompletar?.sugeridos.descripcion ? <SugeridoIA /> : null}
          {!personalizado ? (
            <Campo
              etiqueta="Stock disponible"
              value={stock}
              onChange={onStockChange}
              type="number"
              placeholder={editar ? undefined : 'Ej: 10'}
              estado={stock.trim() ? 'ok' : 'idle'}
            />
          ) : (
            !editar ? (
              <p className="text-sm text-hc-muted">
                En productos personalizados el stock se gestiona al cotizar cada encargo.
              </p>
            ) : null
          )}
          {!personalizado && !editar && onBodegaChange ? (
            <ChipsBodegaProducto bodegaId={bodegaId} onChange={onBodegaChange} />
          ) : null}
        </>
      ) : null}
      {idPaso === 'estado' ? (
        <div>
          <p className="mb-2 text-xs font-medium text-hc-muted">Estado</p>
          <FilaChips valor={estado} opciones={ESTADOS} onChange={onEstadoChange} />
        </div>
      ) : null}
      {errorSubmit ? <p className="text-sm text-hc-danger">{errorSubmit}</p> : null}
    </>
  )
}
