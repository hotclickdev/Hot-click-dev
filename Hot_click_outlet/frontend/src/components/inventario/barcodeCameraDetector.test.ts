import { afterEach, describe, expect, it, vi } from 'vitest'
import { crearDetectorCamara, preferNativeDetector, type NativeBarcodeDetector } from './barcodeCameraDetector'

describe('crearDetectorCamara con el detector nativo (Chrome en Android)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('pide qr_code además de los códigos de barras', async () => {
    const formatos: string[][] = []
    class Detector {
      constructor(opts?: { formats?: string[] }) { formatos.push(opts?.formats ?? []) }
      detect = async () => []
    }
    vi.stubGlobal('window', { BarcodeDetector: Detector })
    vi.stubGlobal('requestAnimationFrame', () => 1)
    vi.stubGlobal('cancelAnimationFrame', () => undefined)

    const video = { readyState: 0 } as HTMLVideoElement
    const escaneo = await crearDetectorCamara(video, { onRaw: () => undefined, isAlive: () => true })
    escaneo?.detener()

    expect(formatos).toEqual([['ean_13', 'ean_8', 'upc_a', 'upc_e', 'code_128', 'qr_code']])
  })
})

type FakeGlobal = { BarcodeDetector?: new () => NativeBarcodeDetector }

describe('preferNativeDetector', () => {
  it('devuelve true si BarcodeDetector existe', () => {
    const fakeWindow: FakeGlobal = {
      BarcodeDetector: class {
        detect = async () => [{ rawValue: '1234' }]
      },
    }
    expect(preferNativeDetector(fakeWindow)).toBe(true)
  })

  it('devuelve false si BarcodeDetector no existe', () => {
    expect(preferNativeDetector({})).toBe(false)
  })

  it('devuelve false si BarcodeDetector no es función', () => {
    const fakeWindow = { BarcodeDetector: 'no-func' } as unknown as FakeGlobal
    expect(preferNativeDetector(fakeWindow)).toBe(false)
  })
})
