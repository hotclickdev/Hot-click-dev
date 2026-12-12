import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Chip } from './ui'
import { cargarBodegasVendedor } from './bodegasVendedorApi'
import { bodegaInicial, type OpcionBodega } from './bodegaProductoHelpers'

type Props = Readonly<{
  bodegaId: string
  onChange: (id: string) => void
}>

/**
 * Bodega donde queda el stock del producto nuevo. Con una sola bodega se usa esa sin preguntar;
 * con varias se elige con chips (la principal viene marcada).
 */
export default function ChipsBodegaProducto({ bodegaId, onChange }: Props) {
  const { t } = useTranslation()
  const [bodegas, setBodegas] = useState<OpcionBodega[]>([])

  useEffect(() => {
    let vivo = true
    cargarBodegasVendedor()
      .then((lista) => {
        if (!vivo) return
        const opciones = lista.map((b) => ({ id: b.id, nombre: b.nombre }))
        setBodegas(opciones)
        const elegida = bodegaInicial(opciones, bodegaId)
        if (elegida && elegida !== bodegaId) onChange(elegida)
      })
      .catch(() => {
        // Sin lista no se envía bodega: el servidor usa la bodega principal del negocio.
      })
    return () => { vivo = false }
    // Solo al montar: bodegaId y onChange cambian con cada elección.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  if (bodegas.length === 0) return null
  if (bodegas.length === 1) {
    return (
      <p className="text-sm text-hc-muted" data-testid="bodega-unica">
        Este stock queda en tu bodega {bodegas[0].nombre}.
      </p>
    )
  }
  return (
    <div>
      <p className="mb-2 text-xs font-medium text-hc-muted">{t('admin.vendedor.producto.bodegaStock')}</p>
      <div className="flex flex-wrap gap-2" role="group" aria-label="Bodega del stock">
        {bodegas.map((b) => (
          <Chip key={b.id} activo={bodegaId === b.id} onClick={() => onChange(b.id)}>
            {b.nombre}
          </Chip>
        ))}
      </div>
    </div>
  )
}
