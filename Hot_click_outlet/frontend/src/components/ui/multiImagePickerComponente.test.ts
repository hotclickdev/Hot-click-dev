// @vitest-environment jsdom
// Pruebas de componente de MultiImagePicker: subida bajo StrictMode, quites rápidos y desmonte durante la subida.
// Se maquetean los módulos pesados (red, canvas, nsfwjs, IndexedDB): lo que se prueba es el manejo de la lista y del ciclo de vida.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { StrictMode, createElement } from 'react'

;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

const uploadImage = vi.fn<(fd: FormData) => Promise<{ data: unknown }>>()
vi.mock('@/services/productService', () => ({ productService: { uploadImage: (fd: FormData) => uploadImage(fd) } }))

const comprimirConMiniatura = vi.fn(async (f: File) => ({ archivo: f, miniatura: null }))
vi.mock('@/utils/comprimirImagen', () => ({
  comprimirConMiniatura: (f: File) => comprimirConMiniatura(f),
  MAX_BYTES_IMAGEN: 10 * 1024 * 1024,
}))

vi.mock('@/utils/avisoDesnudez/confirmarFoto', () => ({ confirmarAntesDeSubir: vi.fn(async () => true) }))

const consultarCupoFondoBlanco = vi.fn(async () => ({ activo: false }))
vi.mock('@/components/ui/fondoBlanco', () => ({
  consultarCupoFondoBlanco: () => consultarCupoFondoBlanco(),
  dataUrlAArchivo: vi.fn(async () => new File(['x'], 'f.jpg')),
}))

vi.mock('@/components/ui/FondoBlancoDialog', () => ({ default: () => null }))

import MultiImagePicker from './MultiImagePicker'

type Montaje = { contenedor: HTMLElement; root: Root; cambios: string[][]; onChange: (urls: string[]) => void }

function montar(imagenes: string[] = [], estricto = false): Montaje {
  const contenedor = document.createElement('div')
  document.body.appendChild(contenedor)
  const cambios: string[][] = []
  const props = { imagenes, onChange: (urls: string[]) => { cambios.push(urls) } }
  const root = createRoot(contenedor)
  const elemento = estricto ? createElement(StrictMode, null, createElement(MultiImagePicker, props)) : createElement(MultiImagePicker, props)
  act(() => { root.render(elemento) })
  return { contenedor, root, cambios, onChange: props.onChange }
}

/** Dispara la subida de `nombres` archivos por el input oculto de archivos. */
function subirArchivos(m: Montaje, nombres: string[]) {
  const input = m.contenedor.querySelector('input[type="file"]') as HTMLInputElement
  const archivos = nombres.map((n) => new File(['x'], n, { type: 'image/png' })) as unknown as FileList
  Object.defineProperty(input, 'files', { value: archivos, configurable: true })
  act(() => { input.dispatchEvent(new Event('change', { bubbles: true })) })
}

/** El botón de quitar es el último botón dentro de cada celda de foto. */
function botonesQuitar(m: Montaje): HTMLButtonElement[] {
  return Array.from(m.contenedor.querySelectorAll('button')).filter((b) => (b.getAttribute('aria-label') ?? '').startsWith('Quitar foto'))
}

function desmontar(m: Montaje) {
  act(() => { m.root.unmount() })
  m.contenedor.remove()
}

beforeEach(() => {
  uploadImage.mockReset()
  comprimirConMiniatura.mockClear()
})

afterEach(() => {
  document.body.innerHTML = ''
})

describe('MultiImagePicker (componente)', () => {
  it('bajo StrictMode, la subida que sigue a un desmonte-remonte sí avisa al padre', async () => {
    const m = montar([], true)
    // La subida queda pendiente hasta que el propio test la resuelve.
    let soltar: (u: string) => void = () => {}
    uploadImage.mockImplementation(() => new Promise<{ data: unknown }>((res) => { soltar = (u) => res({ data: { url: u } }) }))
    subirArchivos(m, ['f1.png'])
    await act(async () => { await Promise.resolve() })
    soltar('nueva')
    await act(async () => { await Promise.resolve() })
    expect(m.cambios).toEqual([['nueva']])
    // Sin spinner colgado: la subida terminó.
    expect(m.contenedor.querySelector('.animate-spin')).toBeNull()
    desmontar(m)
  })

  it('dos quites rápidos antes del re-render del padre no resucitan una foto quitada', () => {
    const m = montar(['a', 'b', 'c'])
    const botones = botonesQuitar(m)
    act(() => { botones[1].dispatchEvent(new MouseEvent('click', { bubbles: true })) })
    act(() => { botones[1].dispatchEvent(new MouseEvent('click', { bubbles: true })) })
    expect(m.cambios).toEqual([['a', 'c'], ['a']])
    desmontar(m)
  })

  it('quitar durante una subida usa la lista ya actualizada al mezclar lo que termina de subir', async () => {
    const m = montar(['a', 'b'])
    let soltar: (u: string) => void = () => {}
    uploadImage.mockImplementation(() => new Promise<{ data: unknown }>((res) => { soltar = (u) => res({ data: { url: u } }) }))
    subirArchivos(m, ['nueva.png'])
    await act(async () => { await Promise.resolve() })
    act(() => { botonesQuitar(m)[0].dispatchEvent(new MouseEvent('click', { bubbles: true })) })
    expect(m.cambios).toEqual([['b']])
    soltar('n')
    await act(async () => { await Promise.resolve() })
    expect(m.cambios).toEqual([['b'], ['b', 'n']])
    desmontar(m)
  })

  it('si el componente se desmonta durante la subida, no avisa al padre al terminar', async () => {
    const m = montar(['a'])
    let soltar: (u: string) => void = () => {}
    uploadImage.mockImplementation(() => new Promise<{ data: unknown }>((res) => { soltar = (u) => res({ data: { url: u } }) }))
    subirArchivos(m, ['x.png'])
    await act(async () => { await Promise.resolve() })
    desmontar(m)
    soltar('tardia')
    await act(async () => { await Promise.resolve() })
    expect(m.cambios).toEqual([])
  })
})
