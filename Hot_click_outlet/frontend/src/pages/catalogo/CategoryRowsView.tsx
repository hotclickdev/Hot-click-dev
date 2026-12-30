import { useMemo } from 'react'
import { motion } from 'framer-motion'
import CategoryRow from './CategoryRow'
import ParentCategoryRow from './ParentCategoryRow'
import { construirFilasCategorias } from './categoryRowsFilas'
import type { Producto } from '@/types/producto'
import type {
  CatalogCategoria,
  CatalogRow,
} from './catalogoTipos'

// ── Vista por filas de categoría (modo exploración sin filtros) ───────────────
export default function CategoryRowsView({
  products, categories, onVerMas, page,
}: {
  products: Producto[]
  categories: CatalogCategoria[]
  onVerMas: (catId: unknown) => void
  page: number
}) {
  const categoryRows = useMemo(
    () => construirFilasCategorias(products, categories),
    [products, categories],
  )

  const rows: CatalogRow[] = categoryRows

  if (rows.length === 0) return null

  return (
    <motion.div key={`cat-rows-p${page}`} initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ duration: 0.2 }}>
      {rows.map((row) => (
        <FilaCatalogo
          key={row.catId}
          row={row}
          onVerMas={onVerMas}
         
        />
      ))}
    </motion.div>
  )
}

function FilaCatalogo({
  row, onVerMas,
}: {
  row: CatalogRow
  onVerMas: (catId: unknown) => void
}) {
  if (row.type === 'parent') {
    return (
      <ParentCategoryRow
        catName={row.catName}
        catId={row.catId}
        childItems={row.childItems}
        totalCount={row.totalCount}
        onVerMas={onVerMas}
       
      />
    )
  }
  return (
    <CategoryRow
      catName={row.catName}
      catId={row.catId}
      products={row.products}
      onVerMas={onVerMas}
     
    />
  )
}
