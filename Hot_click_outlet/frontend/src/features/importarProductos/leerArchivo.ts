import { ErrorArchivo, type Celda, type TablaArchivo } from './tipos'

export const MAX_BYTES = 5 * 1024 * 1024
export const MAX_FILAS = 5000

const SEPARADORES = [';', ',', '\t', '|'] as const

/** UTF-8 (con o sin BOM) o UTF-16 de Excel; si los bytes no son UTF-8 válido, es un CSV de Windows-1252. */
export function decodificarTexto(bytes: Uint8Array): string {
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return new TextDecoder('utf-16le').decode(bytes)
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return new TextDecoder('utf-16be').decode(bytes)
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes)
  } catch {
    return new TextDecoder('windows-1252').decode(bytes)
  }
}

/** El separador que más aparece fuera de comillas en la primera línea con contenido. */
export function detectarSeparador(texto: string): string {
  const cuenta = new Map<string, number>(SEPARADORES.map((s) => [s, 0]))
  let entreComillas = false
  let hayContenido = false
  for (const c of texto) {
    if (c === '"') entreComillas = !entreComillas
    if (entreComillas) continue
    if (c === '\n' || c === '\r') {
      if (hayContenido) break
      continue
    }
    if (c.trim()) hayContenido = true
    const previo = cuenta.get(c)
    if (previo !== undefined) cuenta.set(c, previo + 1)
  }
  let mejor: string = SEPARADORES[0]
  for (const [separador, veces] of cuenta) {
    if (veces > (cuenta.get(mejor) ?? 0)) mejor = separador
  }
  return mejor
}

/** CSV con comillas dobles: respeta separadores, saltos de línea y comillas escapadas («""») dentro de un campo. */
export function separarCsv(texto: string, separador: string): string[][] {
  const filas: string[][] = []
  let fila: string[] = []
  let campo = ''
  let entreComillas = false
  const cerrarFila = () => {
    fila.push(campo)
    filas.push(fila)
    fila = []
    campo = ''
  }

  for (let i = 0; i < texto.length; i++) {
    const c = texto[i]
    if (entreComillas) {
      if (c !== '"') campo += c
      else if (texto[i + 1] === '"') { campo += '"'; i++ }
      else entreComillas = false
    } else if (c === '"' && campo.trim() === '') {
      campo = ''
      entreComillas = true
    } else if (c === separador) {
      fila.push(campo)
      campo = ''
    } else if (c === '\n' || c === '\r') {
      if (c === '\r' && texto[i + 1] === '\n') i++
      cerrarFila()
    } else {
      campo += c
    }
  }
  if (entreComillas) throw new ErrorArchivo('comillas')
  if (campo !== '' || fila.length > 0) cerrarFila()
  return filas
}

const vacia = (celda: Celda | undefined) => celda === undefined || (typeof celda === 'string' && celda.trim() === '')

/** La primera fila con datos son los encabezados; las filas vacías se saltan sin perder la numeración. */
export function armarTabla(matriz: ReadonlyArray<readonly Celda[]>): TablaArchivo {
  const inicio = matriz.findIndex((fila) => fila.some((c) => !vacia(c)))
  if (inicio < 0) throw new ErrorArchivo('vacio')
  const encabezados = matriz[inicio].map((c) => String(c).trim())
  const filas = matriz
    .map((celdas, i) => ({ numero: i + 1, celdas: [...celdas] }))
    .slice(inicio + 1)
    .filter(({ celdas }) => celdas.some((c) => !vacia(c)))
  if (filas.length === 0) throw new ErrorArchivo('sinFilas')
  if (filas.length > MAX_FILAS) throw new ErrorArchivo('muchasFilas')
  return { encabezados, filas }
}

export function leerCsv(bytes: Uint8Array): TablaArchivo {
  let texto = decodificarTexto(bytes)
  // Excel escribe a veces «sep=;» en la primera línea para indicar el separador: se conserva la numeración.
  const declarado = /^sep=(.)\r?\n/i.exec(texto)
  if (declarado) texto = texto.slice(declarado[0].length)
  const matriz = separarCsv(texto, declarado?.[1] ?? detectarSeparador(texto))
  return armarTabla(declarado ? [[], ...matriz] : matriz)
}

type CeldaXlsx = { t?: string; v?: unknown; w?: string }

function valorCelda(celda: CeldaXlsx | undefined): Celda {
  if (!celda || celda.v === undefined || celda.v === null) return ''
  if (celda.t === 'e') return ''
  if (celda.t === 'n' && typeof celda.v === 'number') {
    // Un código con formato «000000» se ve con ceros a la izquierda: se conserva lo que se ve.
    return celda.w && /^0\d+$/.test(celda.w) ? celda.w : celda.v
  }
  return celda.t === 's' || celda.t === 'str' ? String(celda.v) : (celda.w ?? String(celda.v))
}

export async function leerXlsx(bytes: Uint8Array): Promise<TablaArchivo> {
  // Un .xlsx es un ZIP («PK»). Sin esto, la librería leería cualquier texto renombrado como si fuera una hoja.
  if (bytes[0] !== 0x50 || bytes[1] !== 0x4b) throw new ErrorArchivo('ilegible')
  const XLSX = await import('xlsx')
  let hoja
  try {
    const libro = XLSX.read(bytes, { type: 'array', sheetRows: MAX_FILAS + 50 })
    hoja = libro.Sheets[libro.SheetNames[0]]
  } catch {
    throw new ErrorArchivo('ilegible')
  }
  if (!hoja?.['!ref']) throw new ErrorArchivo('vacio')
  const rango = XLSX.utils.decode_range(hoja['!ref'])
  // Una hoja con formato hasta la última columna no debe congelar la pestaña.
  const ultimaColumna = Math.min(rango.e.c, 199)
  const matriz: Celda[][] = []
  for (let r = 0; r <= rango.e.r; r++) {
    const fila: Celda[] = []
    for (let c = 0; c <= ultimaColumna; c++) {
      fila.push(valorCelda(hoja[XLSX.utils.encode_cell({ r, c })] as CeldaXlsx | undefined))
    }
    matriz.push(fila)
  }
  return armarTabla(matriz)
}

export async function leerArchivo(archivo: File): Promise<TablaArchivo> {
  const extension = archivo.name.toLowerCase().split('.').pop()
  if (extension !== 'csv' && extension !== 'xlsx') throw new ErrorArchivo('tipo')
  if (archivo.size > MAX_BYTES) throw new ErrorArchivo('pesado')
  if (archivo.size === 0) throw new ErrorArchivo('vacio')
  const bytes = new Uint8Array(await archivo.arrayBuffer())
  return extension === 'csv' ? leerCsv(bytes) : leerXlsx(bytes)
}
