import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { columnasUnion } from './columnasUnion'

const aqui = __dirname
const hook = readFileSync(resolve(aqui, 'useImportExportBar.ts'), 'utf8')
const modal = readFileSync(resolve(aqui, 'ImportPreviewModal.tsx'), 'utf8')

describe('columnasUnion', () => {
  it('reúne las columnas de todas las filas, en orden de aparición', () => {
    const filas = [
      { a: 1, b: 2 },
      { b: 3, c: 4 },
      { c: 5, d: 6, a: 7 },
    ]
    expect(columnasUnion(filas)).toEqual(['a', 'b', 'c', 'd'])
  })

  it('no repite columnas aunque vuelvan a aparecer', () => {
    const filas = [{ x: 1 }, { x: 2, y: 3 }, { y: 4, x: 5 }]
    expect(columnasUnion(filas)).toEqual(['x', 'y'])
  })

  it('devuelve vacío sin filas y con filas vacías', () => {
    expect(columnasUnion([])).toEqual([])
    expect(columnasUnion([{}, {}])).toEqual([])
  })

  it('no muta las filas', () => {
    const filas = [{ a: 1 }, { b: 2 }]
    columnasUnion(filas)
    expect(filas).toEqual([{ a: 1 }, { b: 2 }])
  })
})

describe('Cierre automático tras importar', () => {
  it('el temporizador de 1,2 s se guarda en una ref y se cancela al cerrar, al elegir otro archivo y al desmontar', () => {
    expect(hook).toContain('setTimeout(')
    expect(hook).toContain('cancelarCierreAuto')
    expect(hook).toMatch(/const closeModal = \(\) => \{[^}]*cancelarCierreAuto\(\)/s)
    expect(hook).toMatch(/const handleFileChange = async \(e: ChangeEvent<HTMLInputElement>\) => \{[\s\S]*?cancelarCierreAuto\(\)/)
    expect(hook).toMatch(/useEffect\(\(\) => \(\) => cancelarCierreAuto\(\), \[\]\)/)
  })

  it('el cierre automático también limpia el aviso de éxito', () => {
    expect(hook).toMatch(/setTimeout\(\(\) => \{[\s\S]*?setModal\(false\)[\s\S]*?setImportOk\(false\)[\s\S]*?\}, 1200\)/)
  })

  it('cerrar la ventana limpia error y aviso de éxito', () => {
    expect(hook).toMatch(/const closeModal = \(\) => \{[\s\S]*?setImportErr\(''\)[\s\S]*?setImportOk\(false\)[\s\S]*?\}/)
  })
})

describe('Lectura de archivos', () => {
  it('una lectura lenta no tapa a la siguiente: solo gana la última', () => {
    expect(hook).toMatch(/const id = \+\+lectura\.current/)
    expect(hook).toMatch(/const rows = await parseFile\(file\)\s*\n\s*if \(id !== lectura\.current\) return/)
    expect(hook).toMatch(/catch \{\s*\n\s*if \(id !== lectura\.current\) return/)
  })

  it('elegir otro archivo cancela el cierre automático y parte limpio', () => {
    expect(hook).toMatch(/handleFileChange[\s\S]*?cancelarCierreAuto\(\)[\s\S]*?setImportErr\(''\)[\s\S]*?setImportOk\(false\)/)
  })
})

describe('Columnas de la vista previa', () => {
  it('salen de la unión de todas las filas, no solo de la primera', () => {
    expect(hook).toContain("import { columnasUnion } from './columnasUnion'")
    expect(hook).toContain('columnasUnion(preview)')
    expect(hook).not.toContain('Object.keys(preview[0])')
  })

  it('las filas sin el dato muestran vacío', () => {
    expect(modal).toContain("String(row[c] ?? '')")
  })
})

describe('Accesibilidad de la vista previa', () => {
  it('la ventana es un diálogo con aria-modal y etiqueta', () => {
    expect(modal).toContain('role="dialog"')
    expect(modal).toContain('aria-modal="true"')
    expect(modal).toContain('aria-labelledby={tituloId}')
    expect(modal).toMatch(/<h2 id=\{tituloId\}/)
  })

  it('atrapa el foco con useFocusTrap sin modificarlo', () => {
    expect(modal).toContain("import { useFocusTrap } from '@/hooks/useFocusTrap'")
    expect(modal).toContain('useFocusTrap(dialogo, true')
  })

  it('cierra con Escape, salvo mientras importa', () => {
    expect(modal).toMatch(/if \(e\.key === 'Escape'\) onClose\(\)/)
    expect(modal).toMatch(/if \(importing\) return undefined/)
  })

  it('el resultado se anuncia: alert si falló y status si salió bien', () => {
    expect(modal).toMatch(/role=\{importErr \? 'alert' : importOk \? 'status' : undefined\}/)
  })

  it('la equis mide al menos 44 px', () => {
    expect(modal).toMatch(/min-w-\[44px\] min-h-\[44px\]/)
  })
})

describe('Cancelar y equis durante la importación', () => {
  it('quedan apagadas mientras dura la importación', () => {
    const equis = modal.slice(0, modal.indexOf('aria-label="Cerrar"'))
    expect(equis).toContain('disabled={importing}')
    const cancelar = modal.slice(modal.indexOf("t('importExport.cancel')") - 600, modal.indexOf("t('importExport.cancel')"))
    expect(cancelar).toContain('disabled={importing}')
  })
})
