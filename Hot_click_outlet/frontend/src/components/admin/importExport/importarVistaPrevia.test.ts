// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ChangeEvent } from 'react'
import i18n from '@/i18n'
import type { TFunction } from 'i18next'
import { act, cleanup, fireEvent, render, renderHook, screen } from '@testing-library/react'
import { columnasUnion } from './columnasUnion'
import { ImportPreviewModal } from './ImportPreviewModal'
import { useImportExportBar } from './useImportExportBar'

const pendingParse = vi.hoisted(
  () => [] as { res: (rows: unknown) => void; rej: (err: unknown) => void }[],
)

vi.mock('@/utils/importExport', () => ({
  parseFile: () =>
    new Promise((res, rej) => {
      pendingParse.push({ res, rej })
    }),
  exportCSV: () => {},
  exportExcel: () => {},
  downloadTemplate: () => {},
}))

const t = i18n.t as unknown as TFunction

type ModalProps = Parameters<typeof ImportPreviewModal>[0]

const propsModal = (over: Partial<ModalProps> = {}): ModalProps => ({
  t,
  preview: [],
  visibleCols: [],
  importErr: '',
  importOk: false,
  confirmLabel: 'Confirmar',
  importing: false,
  onClose: vi.fn(),
  onConfirm: vi.fn(),
  ...over,
})

const eventoArchivo = (nombre: string) =>
  ({
    target: { files: [new File(['x'], nombre, { type: 'text/csv' })], value: nombre },
  }) as unknown as ChangeEvent<HTMLInputElement>

const abrir = (hook: { current: ReturnType<typeof useImportExportBar> }, nombre: string) => {
  act(() => {
    void hook.current.handleFileChange(eventoArchivo(nombre))
  })
}

const resolver = async (i: number, rows: unknown) => {
  act(() => {
    pendingParse[i].res(rows)
  })
  await act(async () => {})
}

const rechazar = async (i: number) => {
  act(() => {
    pendingParse[i].rej(new Error('boom'))
  })
  await act(async () => {})
}

const importarBien = async (hook: { current: ReturnType<typeof useImportExportBar> }) => {
  await act(async () => {
    await hook.current.handleConfirmImport()
  })
}

afterEach(() => {
  cleanup()
  pendingParse.length = 0
  vi.restoreAllMocks()
  vi.useRealTimers()
})

beforeEach(() => {
  vi.useFakeTimers()
})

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
  it('a los 1,2 s cierra el modal y limpia el aviso de éxito', async () => {
    const { result } = renderHook(() => useImportExportBar({ onImport: vi.fn() }))
    abrir(result, 'a.csv')
    await resolver(0, [{ a: 1 }])
    expect(result.current.modal).toBe(true)
    await importarBien(result)
    expect(result.current.importOk).toBe(true)
    act(() => {
      vi.advanceTimersByTime(1200)
    })
    expect(result.current.modal).toBe(false)
    expect(result.current.importOk).toBe(false)
  })

  it('elegir otro archivo cancela el cierre pendiente: el modal queda abierto', async () => {
    const { result } = renderHook(() => useImportExportBar({ onImport: vi.fn() }))
    abrir(result, 'a.csv')
    await resolver(0, [{ a: 1 }])
    await importarBien(result)
    abrir(result, 'b.csv')
    act(() => {
      vi.advanceTimersByTime(1200)
    })
    expect(result.current.modal).toBe(true)
    await resolver(1, [{ b: 2 }])
    expect(result.current.modal).toBe(true)
    expect(result.current.preview).toEqual([{ b: 2 }])
    expect(result.current.importErr).toBe('')
    expect(result.current.importOk).toBe(false)
  })

  it('al desmontar se cancela el cierre pendiente', async () => {
    const clearSpy = vi.spyOn(globalThis, 'clearTimeout')
    const { result, unmount } = renderHook(() => useImportExportBar({ onImport: vi.fn() }))
    abrir(result, 'a.csv')
    await resolver(0, [{ a: 1 }])
    await importarBien(result)
    clearSpy.mockClear()
    unmount()
    expect(clearSpy).toHaveBeenCalled()
  })

  it('cerrar la ventana limpia error y aviso de éxito', async () => {
    const { result } = renderHook(() => useImportExportBar({ onImport: vi.fn() }))
    abrir(result, 'a.csv')
    await rechazar(0)
    expect(result.current.importErr).not.toBe('')
    act(() => {
      result.current.closeModal()
    })
    expect(result.current.importErr).toBe('')
    expect(result.current.importOk).toBe(false)
    expect(result.current.modal).toBe(false)
  })
})

describe('Lectura de archivos', () => {
  it('una lectura lenta no tapa a la siguiente: solo gana la última', async () => {
    const { result } = renderHook(() => useImportExportBar({}))
    abrir(result, 'a.csv')
    abrir(result, 'b.csv')
    await resolver(0, [{ a: 1 }])
    expect(result.current.preview).toEqual([])
    expect(result.current.modal).toBe(false)
    await resolver(1, [{ b: 2 }])
    expect(result.current.preview).toEqual([{ b: 2 }])
    expect(result.current.modal).toBe(true)
  })

  it('el error de una lectura vieja no se anuncia', async () => {
    const { result } = renderHook(() => useImportExportBar({}))
    abrir(result, 'a.csv')
    abrir(result, 'b.csv')
    await rechazar(0)
    expect(result.current.importErr).toBe('')
    await resolver(1, [{ b: 2 }])
    expect(result.current.preview).toEqual([{ b: 2 }])
  })

  it('elegir otro archivo cancela el cierre automático y parte limpio', async () => {
    const { result } = renderHook(() => useImportExportBar({ onImport: vi.fn() }))
    abrir(result, 'a.csv')
    await rechazar(0)
    expect(result.current.importErr).not.toBe('')
    abrir(result, 'b.csv')
    expect(result.current.importErr).toBe('')
    expect(result.current.importOk).toBe(false)
    await resolver(1, [{ b: 2 }])
    expect(result.current.preview).toEqual([{ b: 2 }])
  })
})

describe('Columnas de la vista previa', () => {
  it('salen de la unión de todas las filas, no solo de la primera', async () => {
    const { result } = renderHook(() => useImportExportBar({}))
    abrir(result, 'a.csv')
    await resolver(0, [{ a: 1 }, { b: 2 }, { a: 3, c: 4 }])
    expect(result.current.visibleCols).toEqual(['a', 'b', 'c'])
  })

  it('sin vista previa cae a las columnas configuradas', () => {
    const { result } = renderHook(() => useImportExportBar({ columns: ['x', 'y'] }))
    expect(result.current.visibleCols).toEqual(['x', 'y'])
  })
})

describe('Accesibilidad de la vista previa', () => {
  it('la ventana es un diálogo con aria-modal y etiqueta', () => {
    render(createElement(ImportPreviewModal, propsModal()))
    const dialogo = screen.getByRole('dialog')
    expect(dialogo.getAttribute('aria-modal')).toBe('true')
    const titulo = document.getElementById(dialogo.getAttribute('aria-labelledby') ?? '')
    expect(titulo?.tagName).toBe('H2')
  })

  it('cierra con Escape, salvo mientras importa', () => {
    const onClose = vi.fn()
    render(createElement(ImportPreviewModal, propsModal({ onClose })))
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onClose).toHaveBeenCalledTimes(1)
    cleanup()

    const onCloseImportando = vi.fn()
    render(createElement(ImportPreviewModal, propsModal({ onClose: onCloseImportando, importing: true })))
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(onCloseImportando).not.toHaveBeenCalled()
  })

  it('el resultado se anuncia: alert si falló y status si salió bien', () => {
    const conError = render(createElement(ImportPreviewModal, propsModal({ importErr: 'Boom' })))
    expect(conError.getByText('Boom').getAttribute('role')).toBe('alert')
    cleanup()

    const conExito = render(createElement(ImportPreviewModal, propsModal({ importOk: true })))
    expect(conExito.getByText(i18n.t('importExport.success')).getAttribute('role')).toBe('status')
    cleanup()

    const enPaz = render(createElement(ImportPreviewModal, propsModal()))
    expect(enPaz.getByText(i18n.t('importExport.previewNote')).getAttribute('role')).toBeNull()
  })

  it('la nota es una región viva desde el montaje, no solo cuando aparece el resultado', () => {
    const { getByText } = render(createElement(ImportPreviewModal, propsModal()))
    expect(getByText(i18n.t('importExport.previewNote')).getAttribute('aria-live')).toBe('polite')
  })

  it('la equis mide al menos 44 px', () => {
    const { getByLabelText } = render(createElement(ImportPreviewModal, propsModal()))
    const equis = getByLabelText('Cerrar')
    expect(equis.className).toContain('min-w-[44px]')
    expect(equis.className).toContain('min-h-[44px]')
  })
})

describe('Cancelar y equis durante la importación', () => {
  it('quedan apagadas mientras dura la importación', () => {
    const { getByLabelText, getByText } = render(
      createElement(ImportPreviewModal, propsModal({ importing: true })),
    )
    expect(getByLabelText('Cerrar')).toHaveProperty('disabled', true)
    expect(getByText(i18n.t('importExport.cancel')).closest('button')).toHaveProperty('disabled', true)
    expect(getByText(i18n.t('importExport.importing')).closest('button')).toHaveProperty('disabled', true)
  })
})
