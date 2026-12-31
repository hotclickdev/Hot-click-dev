import { Link } from 'react-router-dom'
import { motion, useReducedMotion } from 'framer-motion'
import { formatoColon } from '@/theme/formatoColon'
import { usePuede } from '@/utils/capacidades'
import { etiquetaPrecioProducto } from './personalizadoProductoHelpers'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { Miniatura } from './ui'
import { etiquetaBodega, type ProductoListaItem } from './productosListaHelpers'

type Props = Readonly<{
  producto: ProductoListaItem
  to: string
}>

/**
 * Fila de producto en Mis Productos (Emp + Seller).
 */
export default function FilaProductoLista({ producto, to }: Props) {
  const reduced = useReducedMotion() ?? false
  // Editar no tiene modo lectura: sin permiso la fila solo muestra.
  const puedeEditar = usePuede('editar')
  const precioLabel = etiquetaPrecioProducto(
    producto.esPersonalizado === true,
    producto.modoPrecioPersonalizado,
    producto.precio,
    producto.precioPersonalizadoMin,
    producto.precioPersonalizadoMax,
  )
  const contenido = (
    <>
      {producto.imagenUrl ? (
        <span className="size-14 shrink-0 overflow-hidden rounded-xl bg-[var(--hc-surface-2)]">
          <ImagenLiviana
            src={producto.imagenUrl}
            anchos={[80, 160]}
            sizes="56px"
            alt=""
            className="size-full object-cover"
            width={56}
            height={56}
          />
        </span>
      ) : (
        <Miniatura />
      )}
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{producto.nombre}</p>
        <div className="mt-1.5 flex flex-wrap items-center gap-2">
          {producto.esPersonalizado ? <Tag>Personalizado</Tag> : <Tag>{producto.categoria}</Tag>}
          <span className="text-[13px] font-bold">
            {precioLabel ?? formatoColon(producto.precio)}
          </span>
          <EstadoBadge estado={producto.estado} />
        </div>
        {etiquetaBodega(producto) ? (
          <p className="mt-1 truncate text-xs text-hc-muted" data-testid="bodega-producto">
            {etiquetaBodega(producto)}
          </p>
        ) : null}
      </div>
    </>
  )
  return (
    <motion.div
      tabIndex={-1}
      whileHover={reduced || !puedeEditar ? undefined : { y: -1 }}
      whileTap={reduced || !puedeEditar ? undefined : { scale: 0.99 }}
      transition={{ duration: 0.15 }}
    >
      {puedeEditar
        ? <Link to={to} className="flex items-center gap-3">{contenido}</Link>
        : <div className="flex items-center gap-3">{contenido}</div>}
    </motion.div>
  )
}

function Tag({ children }: { children: string }) {
  return (
    <span
      className="rounded-full px-2 py-0.5 text-[12px] font-medium"
      style={{ background: 'var(--hc-danger-bg)', color: 'var(--hc-primary-text)' }}
    >
      {children}
    </span>
  )
}

function EstadoBadge({ estado }: { estado: ProductoListaItem['estado'] }) {
  const publicado = estado === 'Publicado'
  return (
    <span
      className="rounded-full px-2 py-0.5 text-[12px] font-medium"
      style={{
        background: publicado ? 'var(--hc-success-bg)' : 'var(--hc-warning-bg)',
        color: publicado ? 'var(--hc-success-text)' : 'var(--hc-warning)',
      }}
    >
      {estado}
    </span>
  )
}
