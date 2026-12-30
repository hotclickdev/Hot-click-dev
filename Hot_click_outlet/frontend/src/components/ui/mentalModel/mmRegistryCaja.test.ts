import { describe, expect, it } from 'vitest'
import { coachPermitido, esRutaConCoach, guiaPara, mmApagado, setMmApagado } from './mmRegistry'
import { ROLES_POS } from '@/utils/sistemaUser'

const RUTAS_CAJA = ['/caja', '/emprendedor/pos', '/pyme/pos', '/negocio-plus/pos'] as const

describe('guía corta de la caja en la ruta real', () => {
  it('guiaPara encuentra la guía en /caja y en el prefijo del plan', async () => {
    const { MM_GUIAS } = await import('./mmRegistry')
    for (const ruta of RUTAS_CAJA) {
      const guia = guiaPara(ruta, 'EMPRENDEDOR')
      expect(guia?.path).toBe(ruta)
      expect(guia?.soloExacta).toBe(true)
      expect(guia?.pasos.map((p) => p.ancla)).toEqual(['pos-buscar', 'pos-cobrar'])
    }
    expect(MM_GUIAS.some((g) => g.path === '/admin/pos')).toBe(false)
  })

  it('los roles de la caja (ROLES_POS) ven la guía', () => {
    for (const rol of ROLES_POS) {
      expect(guiaPara('/caja', rol)?.path).toBe('/caja')
      expect(guiaPara('/pyme/pos', rol)?.path).toBe('/pyme/pos')
    }
    expect(guiaPara('/caja', 'VISITANTE')).toBeNull()
  })

  it('la guía no sale en el historial de la caja', () => {
    expect(guiaPara('/caja/historial', 'CAJERO')).toBeNull()
    expect(guiaPara('/caja/historial/', 'CAJERO')).toBeNull()
    expect(guiaPara('/emprendedor/pos/historial', 'EMPRENDEDOR')).toBeNull()
    expect(guiaPara('/negocio-plus/pos/historial', 'SUPERVISOR')).toBeNull()
  })
})

describe('esRutaConCoach acepta /caja exacta', () => {
  it('/caja con barra final o parámetros sí; /caja/historial no', () => {
    expect(esRutaConCoach('/caja')).toBe(true)
    expect(esRutaConCoach('/caja/')).toBe(true)
    expect(esRutaConCoach('/caja?x=1')).toBe(true)
    expect(esRutaConCoach('/caja/historial')).toBe(false)
  })
})

describe('impersonación y apagado del coach', () => {
  it('«Ver como el negocio» no muestra la guía de la caja', () => {
    expect(coachPermitido('/caja', true)).toBe(false)
    expect(coachPermitido('/emprendedor/pos', true)).toBe(false)
    expect(coachPermitido('/caja', false)).toBe(true)
  })

  it('la opción de apagar guías sigue funcionando', () => {
    const store = new Map<string, string>()
    const memoria: Storage = {
      get length() { return store.size },
      clear: () => store.clear(),
      getItem: (k) => store.get(k) ?? null,
      key: (i) => [...store.keys()][i] ?? null,
      removeItem: (k) => { store.delete(k) },
      setItem: (k, v) => { store.set(k, String(v)) },
    }
    Object.defineProperty(globalThis, 'localStorage', { value: memoria, configurable: true })
    try {
      setMmApagado(true)
      expect(mmApagado()).toBe(true)
      setMmApagado(false)
      expect(mmApagado()).toBe(false)
    } finally {
      Reflect.deleteProperty(globalThis, 'localStorage')
    }
  })
})
