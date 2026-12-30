import type { Producto } from '@/types/producto'
import type {
  CatalogCategoria,
  CatalogChildItem,
  CatalogLeafRow,
  CatalogParentRow,
} from './catalogoTipos'
import { buildCategoryTree } from './catalogoHelpers'
import { categoryScopeIds } from './catalogoFiltros'

// ── Armado de filas del catálogo por categoría (función pura) ────────────────
// Reglas:
// - La fila de una categoría madre con hijas incluye también sus productos
//   propios (guardados directo en la madre) como un elemento al final.
// - Un producto en una subcategoría de tercer nivel o más abajo cuenta dentro
//   de la hija (segundo nivel) que le corresponde, vía categoryScopeIds.
// - «Otros productos» queda solo para productos sin categoría o que apuntan a
//   una categoría que no está en la lista.
// - Cada producto cuenta una sola vez: la suma de las filas es el total.
export function construirFilasCategorias(
  products: Producto[],
  categories: CatalogCategoria[],
): (CatalogParentRow | CatalogLeafRow)[] {
  const tree = buildCategoryTree(categories)

  // Agrupar productos por categoría una sola vez (no se recorre el catálogo
  // por cada categoría).
  const porCategoria = new Map<string, Producto[]>()
  const huerfanos: Producto[] = []
  products.forEach(p => {
    if (!p.categoriaId) {
      huerfanos.push(p)
      return
    }
    const key = String(p.categoriaId)
    const grupo = porCategoria.get(key)
    if (grupo) grupo.push(p)
    else porCategoria.set(key, [p])
  })

  // Descendientes de cada hija directa: categoryScopeIds solo mira padreId,
  // así que se normalizan los demás formatos de padre a ese campo.
  const catsNormalizadas = categories.map(c => ({
    id: c.id,
    padreId: c.padreId ?? c.categoriaPadre?.id ?? c.parentId,
  }))
  const catIdAChild = new Map<string, CatalogCategoria>()
  tree.forEach(parent => {
    (parent.children ?? []).forEach(child => {
      const scope = categoryScopeIds(child.id, catsNormalizadas) ?? new Set([String(child.id)])
      scope.forEach(id => {
        if (!catIdAChild.has(id)) catIdAChild.set(id, child)
      })
    })
  })

  // Un solo recorrido de los grupos asigna cada producto a su fila.
  const prodsPorChild = new Map<string, Producto[]>()
  const prodsPorPadre = new Map<string, Producto[]>()
  const raizIds = new Set(tree.map(r => String(r.id)))
  porCategoria.forEach((prods, catId) => {
    const child = catIdAChild.get(catId)
    if (child) {
      const key = String(child.id)
      const grupo = prodsPorChild.get(key)
      if (grupo) grupo.push(...prods)
      else prodsPorChild.set(key, [...prods])
      return
    }
    if (raizIds.has(catId)) {
      const grupo = prodsPorPadre.get(catId)
      if (grupo) grupo.push(...prods)
      else prodsPorPadre.set(catId, prods)
      return
    }
    // Categoría fuera de la lista (no está en el árbol ni en sus hijas)
    huerfanos.push(...prods)
  })

  const nombreDe = (c: CatalogCategoria) => c.nombreCategoria ?? c.nombre ?? ''
  const result: (CatalogParentRow | CatalogLeafRow)[] = []

  tree.forEach(parent => {
    const propias = prodsPorPadre.get(String(parent.id)) ?? []
    if ((parent.children?.length ?? 0) > 0) {
      // Categoría padre con hijos: 1 producto representativo por hijo
      const itemsHijas = parent.children
        .map(child => {
          const childProds = prodsPorChild.get(String(child.id)) ?? []
          if (childProds.length === 0) return null
          return {
            childId: child.id,
            childName: nombreDe(child),
            product: childProds[0],
            count: childProds.length,
          } satisfies CatalogChildItem
        })
        .filter((item): item is CatalogChildItem => Boolean(item))

      // Ninguna hija tiene productos pero la madre sí: fila normal (leaf)
      if (itemsHijas.length === 0) {
        if (propias.length > 0) {
          result.push({
            type: 'leaf',
            catId: parent.id,
            catName: nombreDe(parent),
            products: propias,
            totalCount: propias.length,
          })
        }
        return
      }

      // Productos propios de la madre, después de las hijas
      const childItems: CatalogChildItem[] = [...itemsHijas]
      if (propias.length > 0) {
        childItems.push({
          childId: parent.id,
          childName: nombreDe(parent),
          product: propias[0],
          count: propias.length,
        })
      }
      result.push({
        type: 'parent',
        catId: parent.id,
        catName: nombreDe(parent),
        childItems,
        totalCount: childItems.reduce((s, i) => s + i.count, 0),
      })
    } else if (propias.length > 0) {
      // Categoría hoja sin hijos
      result.push({
        type: 'leaf',
        catId: parent.id,
        catName: nombreDe(parent),
        products: propias,
        totalCount: propias.length,
      })
    }
  })

  // Productos huérfanos: sin categoría o en categoría fuera de la lista
  if (huerfanos.length > 0) {
    result.push({
      type: 'leaf',
      catId: '__otros__',
      catName: 'Otros productos',
      products: huerfanos,
      totalCount: huerfanos.length,
    })
  }

  // Empates en cantidad: por nombre, para que las filas no cambien de lugar
  return result.sort((a, b) => (b.totalCount - a.totalCount) || a.catName.localeCompare(b.catName))
}
