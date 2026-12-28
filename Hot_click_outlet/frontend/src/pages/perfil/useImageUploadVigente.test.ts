import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ChangeEvent } from 'react'
import { crearSubidaVigente } from './subidaVigente'

describe('subidaVigente (foto de opinión)', () => {
  it('quitar la foto a mitad de la subida deja la respuesta sin efecto', () => {
    const subida = crearSubidaVigente()
    const turno = subida.iniciar()
    subida.invalidar()
    expect(subida.esVigente(turno)).toBe(false)
  })

  it('la respuesta de la subida vigente sí se aplica', () => {
    const subida = crearSubidaVigente()
    const turno = subida.iniciar()
    expect(subida.esVigente(turno)).toBe(true)
  })

  it('una subida vieja no apaga el indicador de una nueva ni muestra su error', () => {
    const subida = crearSubidaVigente()
    const vieja = subida.iniciar()
    const nueva = subida.iniciar()
    expect(subida.esVigente(vieja)).toBe(false)
    expect(subida.esVigente(nueva)).toBe(true)
  })

  it('cada nueva subida invalida a todas las anteriores', () => {
    const subida = crearSubidaVigente()
    const primera = subida.iniciar()
    subida.iniciar()
    const tercera = subida.iniciar()
    expect(subida.esVigente(primera)).toBe(false)
    expect(subida.esVigente(tercera)).toBe(true)
  })

  it('quitar y volver a subir arranca con turno limpio', () => {
    const subida = crearSubidaVigente()
    const primera = subida.iniciar()
    subida.invalidar()
    const segunda = subida.iniciar()
    expect(subida.esVigente(primera)).toBe(false)
    expect(subida.esVigente(segunda)).toBe(true)
  })
})

const hooks = vi.hoisted(() => {
  const celdas: unknown[] = []
  const limpiezas = new Map<number, () => void>()
  let i = 0
  return {
    reiniciar() { celdas.length = 0; limpiezas.clear(); i = 0 },
    nuevoPintado() { i = 0 },
    desmontar() { for (const limpiar of limpiezas.values()) limpiar(); limpiezas.clear() },
    valor(n: number) { return celdas[n] },
    useState(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
      return [celdas[n], (nuevoValor: unknown) => { celdas[n] = nuevoValor }]
    },
    useRef(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = { current: inicial }
      return celdas[n]
    },
    useEffect(efecto: () => (() => void) | void, deps: readonly unknown[]) {
      const n = i++
      const previas = celdas[n] as readonly unknown[] | undefined
      if (previas?.every((d, k) => Object.is(d, deps[k]))) return
      limpiezas.get(n)?.()
      limpiezas.delete(n)
      celdas[n] = deps
      const limpiar = efecto()
      if (limpiar) limpiezas.set(n, limpiar)
    },
  }
})
const subirImagen = vi.hoisted(() => vi.fn())
const urlDeObjeto = vi.hoisted(() => {
  let n = 0
  return { crear: vi.fn(() => `blob:preview-${++n}`), revocar: vi.fn() }
})

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useRef: hooks.useRef,
  useEffect: hooks.useEffect,
}))
vi.mock('@/services/testimonioService', () => ({ testimonioService: { subirImagen } }))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => ({}) }))

import useImageUpload from './useImageUpload'

const toast = vi.fn()
const archivo = () => new File(['x'], 'foto.png', { type: 'image/png' })
const eventoCon = (file: File) => ({ target: { files: [file], value: '' } }) as unknown as ChangeEvent<HTMLInputElement>

type Estado = { imagenUrl: string | null; preview: string | null; uploading: boolean }
const estadoActual = (): Estado => ({
  imagenUrl: hooks.valor(0) as Estado['imagenUrl'],
  preview: hooks.valor(1) as Estado['preview'],
  uploading: hooks.valor(2) as Estado['uploading'],
})

function pintar() {
  hooks.nuevoPintado()
  // eslint-disable-next-line react-hooks/rules-of-hooks -- montaje de prueba: llama el hook directo, sin DOM
  return useImageUpload(toast as unknown as Parameters<typeof useImageUpload>[0])
}

function demorada<T>() {
  let resolver!: (valor: T) => void
  let rechazar!: (error: unknown) => void
  const promesa = new Promise<T>((res, rej) => { resolver = res; rechazar = rej })
  return { promesa, resolver, rechazar }
}

beforeEach(() => {
  hooks.reiniciar()
  subirImagen.mockReset()
  toast.mockReset()
  urlDeObjeto.crear.mockClear()
  urlDeObjeto.revocar.mockReset()
  const URLDePrueba = class extends URL {}
  Object.defineProperty(URLDePrueba, 'createObjectURL', { value: urlDeObjeto.crear, configurable: true })
  Object.defineProperty(URLDePrueba, 'revokeObjectURL', { value: urlDeObjeto.revocar, configurable: true })
  vi.stubGlobal('URL', URLDePrueba)
})
afterEach(() => { vi.unstubAllGlobals() })

describe('useImageUpload (foto de opinión)', () => {
  it('la respuesta de la subida vigente sí se aplica', async () => {
    const img = pintar()
    const respuesta = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValue(respuesta.promesa)
    const enCurso = img.handleFile(eventoCon(archivo()))
    expect(estadoActual().uploading).toBe(true)
    expect(estadoActual().preview).toMatch(/^blob:preview-/)
    respuesta.resolver({ data: { url: 'https://cdn/foto.jpg' } })
    await enCurso
    expect(estadoActual().imagenUrl).toBe('https://cdn/foto.jpg')
    expect(estadoActual().uploading).toBe(false)
    expect(toast).not.toHaveBeenCalled()
    expect(urlDeObjeto.revocar).not.toHaveBeenCalled()
  })

  it('reset() a mitad de la subida deja la respuesta sin efecto y suelta el preview', async () => {
    const img = pintar()
    const respuesta = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValue(respuesta.promesa)
    const enCurso = img.handleFile(eventoCon(archivo()))
    const urlPreview = estadoActual().preview as string
    img.reset()
    expect(estadoActual().imagenUrl).toBeNull()
    expect(estadoActual().preview).toBeNull()
    expect(estadoActual().uploading).toBe(false)
    expect(urlDeObjeto.revocar).toHaveBeenCalledWith(urlPreview)
    respuesta.resolver({ data: { url: 'https://cdn/foto.jpg' } })
    await enCurso
    expect(estadoActual().imagenUrl).toBeNull()
    expect(estadoActual().preview).toBeNull()
    expect(estadoActual().uploading).toBe(false)
    expect(toast).not.toHaveBeenCalled()
  })

  it('una subida vieja no aplica su respuesta sobre la nueva', async () => {
    const img = pintar()
    const vieja = demorada<{ data: { url: string } }>()
    const nueva = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValueOnce(vieja.promesa).mockReturnValueOnce(nueva.promesa)
    const enVieja = img.handleFile(eventoCon(archivo()))
    const enNueva = img.handleFile(eventoCon(archivo()))
    vieja.resolver({ data: { url: 'https://cdn/vieja.jpg' } })
    await enVieja
    expect(estadoActual().imagenUrl).toBeNull()
    expect(estadoActual().uploading).toBe(true)
    expect(toast).not.toHaveBeenCalled()
    nueva.resolver({ data: { url: 'https://cdn/nueva.jpg' } })
    await enNueva
    expect(estadoActual().imagenUrl).toBe('https://cdn/nueva.jpg')
    expect(estadoActual().uploading).toBe(false)
  })

  it('una subida vieja no muestra su error ni suelta el preview de la nueva', async () => {
    const img = pintar()
    const vieja = demorada<{ data: { url: string } }>()
    const nueva = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValueOnce(vieja.promesa).mockReturnValueOnce(nueva.promesa)
    const enVieja = img.handleFile(eventoCon(archivo()))
    const enNueva = img.handleFile(eventoCon(archivo()))
    const urlPreviewNueva = estadoActual().preview as string
    vieja.rechazar(new Error('sin red'))
    await enVieja
    expect(toast).not.toHaveBeenCalled()
    expect(estadoActual().preview).toBe(urlPreviewNueva)
    expect(urlDeObjeto.revocar).toHaveBeenCalledTimes(1)
    nueva.resolver({ data: { url: 'https://cdn/nueva.jpg' } })
    await enNueva
    expect(estadoActual().imagenUrl).toBe('https://cdn/nueva.jpg')
  })

  it('la respuesta con error de la subida vigente muestra el toast y suelta el preview', async () => {
    const img = pintar()
    const respuesta = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValue(respuesta.promesa)
    const enCurso = img.handleFile(eventoCon(archivo()))
    const urlPreview = estadoActual().preview as string
    respuesta.rechazar({ response: { data: { message: 'La imagen es muy grande' } } })
    await enCurso
    expect(toast).toHaveBeenCalledExactlyOnceWith({ message: 'La imagen es muy grande', type: 'error' })
    expect(estadoActual().imagenUrl).toBeNull()
    expect(estadoActual().preview).toBeNull()
    expect(estadoActual().uploading).toBe(false)
    expect(urlDeObjeto.revocar).toHaveBeenCalledWith(urlPreview)
  })

  it('al desmontar, la respuesta en curso no pinta', async () => {
    const img = pintar()
    const respuesta = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValue(respuesta.promesa)
    const enCurso = img.handleFile(eventoCon(archivo()))
    hooks.desmontar()
    respuesta.resolver({ data: { url: 'https://cdn/foto.jpg' } })
    await enCurso
    expect(estadoActual().imagenUrl).toBeNull()
    expect(toast).not.toHaveBeenCalled()
  })

  it('al desmontar, el error en curso no muestra toast', async () => {
    const img = pintar()
    const respuesta = demorada<{ data: { url: string } }>()
    subirImagen.mockReturnValue(respuesta.promesa)
    const enCurso = img.handleFile(eventoCon(archivo()))
    hooks.desmontar()
    respuesta.rechazar(new Error('sin red'))
    await enCurso
    expect(toast).not.toHaveBeenCalled()
    expect(estadoActual().imagenUrl).toBeNull()
  })
})
