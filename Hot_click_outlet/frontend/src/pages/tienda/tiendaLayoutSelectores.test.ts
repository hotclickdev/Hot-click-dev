import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import useTiendaStore from '@/store/tiendaStore'
import useUiStore from '@/store/uiStore'
import type { Producto } from '@/types/producto'
import type { StoreApi } from 'zustand'

const layout = readFileSync(new URL('./TiendaLayout.tsx', import.meta.url), 'utf8')
const manager = readFileSync(new URL('../../app/HtmlClassManager.tsx', import.meta.url), 'utf8')

const producto = { id: 7, nombre: 'Café de altura', precio: 1000 } as unknown as Producto

function avisoCuandoCambia<S, T>(store: StoreApi<S>, selector: (estado: S) => T, valores: T[]) {
  let previo = selector(store.getState())
  return store.subscribe((estado) => {
    const valor = selector(estado)
    if (valor !== previo) {
      valores.push(valor)
      previo = valor
    }
  })
}

describe('selectores por dato en TiendaLayout', () => {
  it('no lee el store completo', () => {
    expect(layout.includes('useTiendaStore()')).toBe(false)
    expect(layout.includes('useTiendaStore((s) => s.empresa)')).toBe(true)
    expect(layout.includes('useTiendaStore((s) => s.setEmpresa)')).toBe(true)
    expect(layout.includes('useTiendaStore((s) => s.totalItems())')).toBe(true)
    expect(layout.includes('useTiendaStore((s) => s.totalImporte())')).toBe(true)
  })

  it('ningún selector devuelve objeto o lista nueva', () => {
    expect(layout.includes('(s) => ({')).toBe(false)
    expect(layout.includes('(s) => ([')).toBe(false)
  })

  it('agregar, cambiar y quitar un producto actualizan contador y total', () => {
    useTiendaStore.getState().vaciarCarrito()
    const cantidades: number[] = []
    const importes: number[] = []
    const quitarCantidad = avisoCuandoCambia(useTiendaStore, (s) => s.totalItems(), cantidades)
    const quitarImporte = avisoCuandoCambia(useTiendaStore, (s) => s.totalImporte(), importes)

    useTiendaStore.getState().agregarAlCarrito(producto)
    useTiendaStore.getState().actualizarCantidad(7, 3)
    useTiendaStore.getState().quitarDelCarrito(7)

    quitarCantidad()
    quitarImporte()
    expect(cantidades).toEqual([1, 3, 0])
    expect(importes).toEqual([1000, 3000, 0])
  })

  it('seleccionar solo la función deja el contador sin actualizar', () => {
    useTiendaStore.getState().vaciarCarrito()
    const valores: (() => number)[] = []
    const quitar = avisoCuandoCambia(useTiendaStore, (s) => s.totalItems, valores)

    useTiendaStore.getState().agregarAlCarrito(producto)
    useTiendaStore.getState().actualizarCantidad(7, 3)
    useTiendaStore.getState().quitarDelCarrito(7)

    quitar()
    expect(valores).toEqual([])
  })
})

describe('selectores por campo en HtmlClassManager', () => {
  it('no lee el store completo y cada campo tiene su selector', () => {
    expect(manager.includes('useUiStore()')).toBe(false)
    expect(manager.includes('useUiStore((s) => s.theme)')).toBe(true)
    expect(manager.includes('useUiStore((s) => s.fontSize)')).toBe(true)
    expect(manager.includes('useUiStore((s) => s.highContrast)')).toBe(true)
    expect(manager.includes('useUiStore((s) => s.reduceMotion)')).toBe(true)
    expect(manager.includes('useUiStore((s) => s.language)')).toBe(true)
  })

  it('ningún selector devuelve objeto o lista nueva', () => {
    expect(manager.includes('(s) => ({')).toBe(false)
    expect(manager.includes('(s) => ([')).toBe(false)
  })

  it('un cambio que el tema no usa no redibuja HtmlClassManager', () => {
    useUiStore.getState().setSearchOpen(false)
    useUiStore.getState().setTheme('light')
    const campos = [
      (s: { theme: string }) => s.theme,
      (s: { fontSize: string }) => s.fontSize,
      (s: { highContrast: boolean }) => s.highContrast,
      (s: { reduceMotion: boolean }) => s.reduceMotion,
      (s: { language: string }) => s.language,
    ]
    const suscripciones = campos.map((selector) => {
      const valores: unknown[] = []
      return { quitar: avisoCuandoCambia(useUiStore, selector, valores), valores }
    })

    useUiStore.getState().setSearchOpen(true)
    for (const { valores } of suscripciones) expect(valores).toEqual([])

    useUiStore.getState().setTheme('dark')
    useUiStore.getState().setSearchOpen(false)
    suscripciones.forEach(({ quitar, valores }, i) => {
      quitar()
      expect(valores.length).toBe(i === 0 ? 1 : 0)
    })
    useUiStore.getState().setTheme('light')
  })
})
