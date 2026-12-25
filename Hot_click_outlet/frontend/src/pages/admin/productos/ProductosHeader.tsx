import Button from '@/components/ui/Button'
import ImportExportBar from '@/components/admin/ImportExportBar'
import EmpresaProfileCard from '@/components/admin/EmpresaProfileCard'
import {
  COLUMNAS_EXPORT,
  COLUMNAS_IMPORT,
  filasExportProductos,
  mapImportRow,
} from './productosHelpers'
import type { BodegaAdmin, FilaImportProducto, ProductoAdmin } from './productosHelpers'
import TextoMas from '@/components/ui/TextoMas'
import type { TFunction } from 'i18next'

export type ProductosHeaderProps = {
  t: TFunction
  filteredCount: number
  totalProds: number
  products: ProductoAdmin[]
  bodegas: BodegaAdmin[]
  onImport: (rows: unknown[]) => void
  onNuevo: () => void
  vistaSimple?: boolean
}

export default function ProductosHeader({ t, filteredCount, totalProds, products, bodegas, onImport, onNuevo, vistaSimple }: ProductosHeaderProps) {
  return (
    <div className="flex items-start justify-between gap-4 flex-wrap">
      <div className="flex items-center gap-4 flex-wrap">
        <div>
          <h1 className="text-2xl font-bold" style={{ fontFamily: 'var(--font-display)', color: 'var(--hc-text)' }}>{t('admin.products.title')}</h1>
          <p className="text-sm mt-1" style={{ color: 'var(--hc-muted)' }}>{t('admin.products.countOf', { filtered: filteredCount, total: totalProds })}</p>
        </div>
        <div className="flex flex-col items-start gap-0.5">
          <span className="text-[10px]" style={{ color: 'var(--hc-muted)' }}>{t('admin.products.account')}</span>
          <EmpresaProfileCard totalProductos={totalProds} />
        </div>
      </div>
      <div className="flex items-center gap-3 flex-wrap">
        {!vistaSimple && (
          <>
            <ImportExportBar
              data={filasExportProductos(products)}
              columns={COLUMNAS_EXPORT}
              filename="productos"
              sheetName="Productos"
              importColumns={COLUMNAS_IMPORT}
              mapImportRow={(row: FilaImportProducto) => mapImportRow(row, bodegas[0]?.id)}
              onImport={onImport}
            />
          </>
        )}
        <Button onClick={onNuevo} data-mm="nuevo-producto"><TextoMas>{t('admin.products.new')}</TextoMas></Button>
      </div>
    </div>
  )
}
