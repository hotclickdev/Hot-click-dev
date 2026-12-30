import { describe, expect, it } from 'vitest'
import * as XLSX from 'xlsx'
import i18n from '@/i18n'
import { armarCsv, celdaCsv, filasPlantilla } from './descargas'
import { MAX_BYTES, MAX_FILAS, decodificarTexto, detectarSeparador, leerArchivo, leerCsv, leerXlsx, separarCsv } from './leerArchivo'
import { asignarColumna, camposFaltantes, mapeoVacio, normalizarTexto, sugerirMapeo } from './mapeo'
import { leerNumero } from './numeros'
import { CAMPOS, ErrorArchivo, type Campo } from './tipos'

const utf8 = (texto: string) => new TextEncoder().encode(texto)
/** Latin-1 coincide con Windows-1252 en las tildes y la ñ. */
const latin1 = (texto: string) => Uint8Array.from(texto, (c) => c.charCodeAt(0))

function libro(filas: unknown[][], ajustar?: (hoja: XLSX.WorkSheet) => void): Uint8Array {
  const hoja = XLSX.utils.aoa_to_sheet(filas)
  ajustar?.(hoja)
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, hoja, 'Hoja1')
  return new Uint8Array(XLSX.write(wb, { type: 'array', bookType: 'xlsx' }) as ArrayBuffer)
}

describe('codificación', () => {
  it('lee UTF-8 con y sin BOM', () => {
    expect(decodificarTexto(utf8('Cañón'))).toBe('Cañón')
    expect(decodificarTexto(utf8('\uFEFFCañón'))).toBe('Cañón')
  })

  it('lee Windows-1252, incluido el euro (0x80), cuando no es UTF-8 válido', () => {
    expect(decodificarTexto(latin1('Cañón'))).toBe('Cañón')
    expect(decodificarTexto(Uint8Array.from([0x80, 0xf1]))).toBe('€ñ')
  })

  it('lee el «Texto Unicode» de Excel (UTF-16 LE)', () => {
    const texto = '\uFEFFñ'
    const bytes = new Uint8Array(new Uint16Array([...texto].map((c) => c.charCodeAt(0))).buffer)
    expect(decodificarTexto(bytes)).toBe('ñ')
  })
})

describe('CSV', () => {
  it('respeta comillas, separadores, saltos de línea y comillas escapadas dentro del campo', () => {
    const texto = 'nombre;nota\r\n"Mesa; grande";"dice ""hola""\ny sigue"\r\n'
    expect(separarCsv(texto, ';')).toEqual([['nombre', 'nota'], ['Mesa; grande', 'dice "hola"\ny sigue']])
  })

  it('una comilla suelta dentro de un campo es texto: 24" no abre comillas', () => {
    expect(separarCsv('Monitor 24";5', ';')).toEqual([['Monitor 24"', '5']])
  })

  it('una comilla sin cerrar es un error claro', () => {
    expect(() => separarCsv('"Mesa;5', ';')).toThrow(new ErrorArchivo('comillas'))
  })

  it('detecta el separador sin contar lo que va entre comillas', () => {
    expect(detectarSeparador('"a,b,c,d";precio\n')).toBe(';')
    expect(detectarSeparador('nombre,precio\n')).toBe(',')
    expect(detectarSeparador('nombre\tprecio\n')).toBe('\t')
  })

  it('conserva el número de fila de Excel aunque haya filas vacías', () => {
    const tabla = leerCsv(utf8('nombre;precio\nMesa;10\n;\n\nSilla;20\n'))
    expect(tabla.encabezados).toEqual(['nombre', 'precio'])
    expect(tabla.filas.map((f) => f.numero)).toEqual([2, 5])
  })

  it('acepta la línea «sep=» de Excel', () => {
    const tabla = leerCsv(utf8('sep=|\r\nnombre|precio\r\nMesa, grande|10\r\n'))
    expect(tabla.filas).toEqual([{ numero: 3, celdas: ['Mesa, grande', '10'] }])
  })

  it.each([
    ['', 'vacio'],
    ['nombre;precio\n', 'sinFilas'],
    [`nombre\n${'x\n'.repeat(MAX_FILAS + 1)}`, 'muchasFilas'],
  ])('archivo sin contenido útil → %#', (texto, codigo) => {
    expect(() => leerCsv(utf8(texto))).toThrow(new ErrorArchivo(codigo))
  })
})

describe('Excel', () => {
  it('conserva los códigos de barras largos y los ceros a la izquierda por formato', async () => {
    const bytes = libro([['nombre', 'codigo', 'precio'], ['Café', 7441001234567, 1500.5], ['Té', 123, 900]], (hoja) => {
      hoja.B3.z = '000000'
    })
    const tabla = await leerXlsx(bytes)
    expect(tabla.filas).toEqual([
      { numero: 2, celdas: ['Café', 7441001234567, 1500.5] },
      { numero: 3, celdas: ['Té', '000123', 900] },
    ])
  })

  it('un texto renombrado a .xlsx no se lee como hoja', async () => {
    await expect(leerXlsx(utf8('nombre;precio\nMesa;1'))).rejects.toEqual(new ErrorArchivo('ilegible'))
  })

  it('un ZIP que no es un libro da error legible', async () => {
    await expect(leerXlsx(Uint8Array.from([0x50, 0x4b, 3, 4, 0, 0]))).rejects.toBeInstanceOf(ErrorArchivo)
  })

  it('valida extensión y peso antes de leer', async () => {
    await expect(leerArchivo(new File(['a'], 'lista.pdf'))).rejects.toEqual(new ErrorArchivo('tipo'))
    await expect(leerArchivo(new File([new Uint8Array(MAX_BYTES + 1)], 'lista.csv'))).rejects.toEqual(new ErrorArchivo('pesado'))
    expect((await leerArchivo(new File(['nombre\nMesa'], 'LISTA.CSV'))).filas).toHaveLength(1)
  })
})

describe('leerNumero', () => {
  it.each([
    ['1500', 1500], ['₡1.500', 1500], ['1,500', 1500], ['1 500', 1500], ['1\u00a0500', 1500], ['1.234.567', 1234567],
    ['1.500,50', 1500.5], ['1,500.50', 1500.5], ['1500,5', 1500.5], ['12.50', 12.5], ['1,5', 1.5], ['0,500', 0.5],
    ['-3', -3], ['CRC 900', 900], ['?1.500', 1500], ['¢1.500', 1500],
  ])('%s → %d', (texto, valor) => {
    expect(leerNumero(texto)).toBe(valor)
  })

  it.each(['', 'gratis', '1.50.0', '1,23,456', '10 a 20 c/u', '5.', '.', '12,34.567,8'])('«%s» no se adivina', (texto) => {
    expect(leerNumero(texto)).toBeNull()
  })

  it('un número de Excel pasa tal cual (1.5 no son miles)', () => {
    expect(leerNumero(1.5)).toBe(1.5)
  })
})

describe('mapeo de columnas', () => {
  it('sugiere por nombre aunque cambien tildes, mayúsculas y orden', () => {
    expect(sugerirMapeo(['CÓDIGO', 'Código de Barras', 'Artículo', 'Precio de Venta', 'Existencias', 'Categoría', 'Detalle'])).toEqual({
      sku: 0, barcode: 1, nombre: 2, precio: 3, stock: 4, categoria: 5, descripcion: 6,
    })
  })

  it('no confunde el costo ni el stock mínimo', () => {
    const mapeo = sugerirMapeo(['Producto', 'Precio de compra', 'Stock mínimo', 'Precio'])
    expect(mapeo).toMatchObject({ nombre: 0, precio: 3, stock: null })
    expect(sugerirMapeo(['Producto', 'Costo']).precio).toBeNull()
  })

  it('usa cada columna una sola vez, también al cambiarla a mano', () => {
    const mapeo = sugerirMapeo(['Nombre', 'Precio'])
    expect(asignarColumna(mapeo, 'descripcion', 0)).toMatchObject({ nombre: null, descripcion: 0, precio: 1 })
    expect(asignarColumna(mapeo, 'precio', null).precio).toBeNull()
  })

  it('dice qué obligatorios faltan', () => {
    expect(camposFaltantes(mapeoVacio())).toEqual(['nombre', 'precio'])
    expect(camposFaltantes(sugerirMapeo(['Nombre', 'Precio']))).toEqual([])
  })

  it.each(['es', 'en', 'pt'])('la plantilla en %s se reconoce sola', (lng) => {
    const textos = (clave: string) => i18n.t(`importarProductos.${clave}`, { lng })
    const columnas = Object.fromEntries(CAMPOS.map((c) => [c, textos(`campos.${c}`)])) as Record<Campo, string>
    const csv = armarCsv(filasPlantilla({ columnas, ejemplo: { ...columnas, nombre: textos('plantilla.ejemploNombre') } }))
    const tabla = leerCsv(utf8(csv))
    expect(sugerirMapeo(tabla.encabezados)).toEqual(Object.fromEntries(CAMPOS.map((c, i) => [c, i])))
    // validar.ts reconoce la fila de ejemplo por este prefijo.
    expect(String(tabla.filas[0].celdas[0])).toMatch(/^(ejemplo|example|exemplo):/i)
  })

  it('normaliza tildes, signos y espacios', () => {
    expect(normalizarTexto('  Código   de_Barras* ')).toBe('codigo de barras')
  })
})

describe('CSV de salida', () => {
  it('neutraliza fórmulas y escapa comillas y separadores', () => {
    expect(celdaCsv('=HYPERLINK("x")')).toBe('"\'=HYPERLINK(""x"")"')
    expect(celdaCsv('+cmd')).toBe("'+cmd")
    expect(celdaCsv('+1')).toBe('+1') // literal numérico: no es fórmula (misma regla que importExport)
    expect(celdaCsv(' @a')).toBe("' @a")
    expect(celdaCsv('a;b')).toBe('"a;b"')
    expect(celdaCsv(-5)).toBe('-5')
  })
})
