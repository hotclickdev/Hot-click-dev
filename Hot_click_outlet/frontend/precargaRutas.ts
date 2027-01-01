/**
 * Las páginas van en chunks aparte (`lazy`): sin ayuda, el navegador recién los conoce cuando ya bajó y ejecutó el JS
 * inicial, y después descubre las dependencias de cada uno. En el build se anota qué archivos necesita cada ruta de
 * entrada y `public/js/arranque.js` los precarga en paralelo con el JS inicial.
 */
export type ChunkPrecarga = { fileName: string; facadeModuleId: string | null; imports: string[] }

/** Rutas de entrada (las claves las usa `public/js/arranque.js`) y las páginas que montan. */
const PAGINAS = {
  inicio: ['src/pages/HomePage.tsx', 'src/pages/home/marcasV2/VistaMarcas.tsx'],
  producto: ['src/pages/ProductDetailPage.tsx'],
  tienda: ['src/pages/tienda/TiendaLayout.tsx', 'src/pages/tienda/TiendaHomePage.tsx'],
  tiendaProducto: ['src/pages/tienda/TiendaLayout.tsx', 'src/pages/tienda/TiendaProductoPage.tsx'],
} as const

/** `a`: archivos sin repetir; `r`: por ruta, posiciones dentro de `a`. */
export type ListaPrecarga = { a: string[]; r: Record<keyof typeof PAGINAS, number[]> }

/** Archivos (página + imports estáticos, en cadena) de cada ruta, menos los que el HTML ya pide. */
export function listaPrecarga(chunks: readonly ChunkPrecarga[], html: string): ListaPrecarga {
  const porArchivo = new Map(chunks.map((c) => [c.fileName, c]))
  const archivos: string[] = []
  const indice = (archivo: string) => {
    const i = archivos.indexOf(archivo)
    return i === -1 ? archivos.push(archivo) - 1 : i
  }
  const deRuta = (paginas: readonly string[]) => {
    const vistos = new Set<string>()
    const visitar = (archivo: string) => {
      if (vistos.has(archivo)) return
      vistos.add(archivo)
      porArchivo.get(archivo)?.imports.forEach(visitar)
    }
    for (const pagina of paginas) {
      const chunk = chunks.find((c) => c.facadeModuleId?.replaceAll('\\', '/').endsWith(`/${pagina}`))
      // Si alguien mueve la página, el build avisa en vez de perder la precarga en silencio.
      if (!chunk) throw new Error(`precargaRutas: no hay chunk para ${pagina}`)
      visitar(chunk.fileName)
    }
    return [...vistos].filter((archivo) => !html.includes(`/${archivo}"`)).map((archivo) => indice(`/${archivo}`))
  }
  const r = Object.fromEntries(Object.entries(PAGINAS).map(([ruta, paginas]) => [ruta, deRuta(paginas)])) as ListaPrecarga['r']
  return { a: archivos, r }
}
