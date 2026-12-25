/** Celda leída del archivo. Los números de Excel llegan como `number`; todo lo demás, como texto. */
export type Celda = string | number

export type TablaArchivo = Readonly<{
  encabezados: string[]
  filas: ReadonlyArray<Readonly<{ numero: number; celdas: Celda[] }>>
}>

export const CAMPOS = ['nombre', 'precio', 'stock', 'sku', 'barcode', 'categoria', 'descripcion'] as const
export type Campo = (typeof CAMPOS)[number]
export const CAMPOS_OBLIGATORIOS: readonly Campo[] = ['nombre', 'precio']

/** Índice de la columna del archivo para cada campo; null = no se importa. */
export type Mapeo = Record<Campo, number | null>

/** `codigo` es la clave de texto en `importarProductos.problemas.*`. */
export type Problema = Readonly<{ codigo: string; datos?: Record<string, string | number> }>

export type CategoriaOpcion = Readonly<{ id: number; nombre: string }>

export type ProductoImportado = Readonly<{
  nombre: string
  precio: number
  stock: number
  sku: string
  barcode: string
  categoriaId: number
  descripcion: string
}>

export type FilaValidada = Readonly<{
  /** Número de fila tal como se ve en Excel (el encabezado cuenta). */
  numero: number
  nombre: string
  precio: number | null
  stock: number | null
  sku: string
  barcode: string
  categoria: string
  errores: Problema[]
  avisos: Problema[]
  /** null si la fila tiene errores: no se envía. */
  producto: ProductoImportado | null
}>

/** Error de lectura del archivo; `codigo` es la clave en `importarProductos.archivo.errores.*`. */
export class ErrorArchivo extends Error {
  readonly codigo: string

  constructor(codigo: string) {
    super(codigo)
    this.name = 'ErrorArchivo'
    this.codigo = codigo
  }
}
