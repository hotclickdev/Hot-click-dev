import type { FilaImport } from './useImportExportBar'

/** Unión de las columnas de todas las filas, en orden de aparición y sin repetir. */
export function columnasUnion(rows: FilaImport[]): string[] {
  const vistas = new Set<string>()
  const orden: string[] = []
  for (const fila of rows) {
    for (const col of Object.keys(fila)) {
      if (!vistas.has(col)) {
        vistas.add(col)
        orden.push(col)
      }
    }
  }
  return orden
}
