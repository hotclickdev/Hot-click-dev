import { neutralizarFormula } from '../../utils/neutralizarFormula'
import { CAMPOS, type Campo } from './tipos'

type Fila = ReadonlyArray<string | number>

/**
 * Neutraliza fórmulas (helper común con utils/importExport) y escapa para CSV con «;». También entrecomilla las
 * comas: en un Excel que separa con «,», `x,=cmd` se partiría y dejaría `=cmd` sola en otra celda.
 */
export function celdaCsv(valor: string | number): string {
  if (typeof valor === 'number') return String(valor)
  const seguro = String(neutralizarFormula(valor))
  return /[;,"\r\n]/.test(seguro) ? `"${seguro.replaceAll('"', '""')}"` : seguro
}

/** «;» y BOM: es como Excel en español abre las tildes y las columnas bien con doble clic. */
export function armarCsv(filas: readonly Fila[]): string {
  return `\uFEFF${filas.map((fila) => fila.map(celdaCsv).join(';')).join('\r\n')}\r\n`
}

function descargar(blob: Blob, nombre: string) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = nombre
  a.click()
  URL.revokeObjectURL(url)
}

export function descargarCsv(filas: readonly Fila[], nombre: string) {
  descargar(new Blob([armarCsv(filas)], { type: 'text/csv;charset=utf-8' }), nombre)
}

export type TextosPlantilla = Readonly<{ columnas: Record<Campo, string>; ejemplo: Record<Campo, string | number> }>

export function filasPlantilla({ columnas, ejemplo }: TextosPlantilla): Fila[] {
  return [CAMPOS.map((c) => columnas[c]), CAMPOS.map((c) => ejemplo[c])]
}

export async function descargarPlantillaXlsx(textos: TextosPlantilla, nombre: string) {
  const XLSX = await import('xlsx')
  const hoja = XLSX.utils.aoa_to_sheet(filasPlantilla(textos).map((f) => [...f]))
  hoja['!cols'] = CAMPOS.map((c) => ({ wch: c === 'nombre' || c === 'descripcion' ? 36 : 18 }))
  const libro = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(libro, hoja, 'HotClick')
  const datos = XLSX.write(libro, { type: 'array', bookType: 'xlsx' }) as ArrayBuffer
  descargar(new Blob([datos], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), nombre)
}
