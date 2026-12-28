import { describe, expect, it } from 'vitest'
import type { Vitrina } from './useVitrinaEditable'
import { vitrinaTrasGuardar, type EnvioTextos } from './vitrinaGuardado'

const base: Vitrina = {
  nombre: 'Mi tienda',
  tagline: 'Outlet oficial',
  descripcion: 'Texto visible',
  logoUrl: 'https://cdn/logo.png',
  portadaUrl: 'https://cdn/portada.png',
  descRaw: '',
  inicial: 'M',
}

describe('vitrinaTrasGuardar', () => {
  it('aplica el nombre recortado y la descripcion enviada cuando nada cambió', () => {
    const envio: EnvioTextos = { nombre: 'Mi tienda', descripcion: 'texto crudo' }
    const res = vitrinaTrasGuardar(base, envio)
    expect(res.nombre).toBe('Mi tienda')
    expect(res.descRaw).toBe('texto crudo')
    expect(res.inicial).toBe('M')
  })

  it('conserva la foto recién subida mientras se guardaban los textos', () => {
    const envio: EnvioTextos = { nombre: 'Mi tienda', descripcion: 'texto crudo' }
    const res = vitrinaTrasGuardar({ ...base, logoUrl: 'https://cdn/logo-nuevo.png', portadaUrl: 'https://cdn/portada-nueva.png' }, envio)
    expect(res.logoUrl).toBe('https://cdn/logo-nuevo.png')
    expect(res.portadaUrl).toBe('https://cdn/portada-nueva.png')
  })

  it('mantiene el nombre que se siguió escribiendo durante el guardado', () => {
    const envio: EnvioTextos = { nombre: 'Mi tienda', descripcion: 'texto crudo' }
    const res = vitrinaTrasGuardar({ ...base, nombre: 'Mi tienda renovada' }, envio)
    expect(res.nombre).toBe('Mi tienda renovada')
    expect(res.descRaw).toBe('texto crudo')
    expect(res.inicial).toBe('M')
  })

  it('recorta el nombre y recalcula la inicial al aplicar', () => {
    const envio: EnvioTextos = { nombre: '  Nueva tienda ', descripcion: 'texto crudo' }
    const res = vitrinaTrasGuardar({ ...base, nombre: '  Nueva tienda ', inicial: 'X' }, envio)
    expect(res.nombre).toBe('Nueva tienda')
    expect(res.inicial).toBe('N')
  })
})
