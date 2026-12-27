import { describe, expect, it } from 'vitest'
import { ALIAS_EMPRENDEDOR } from '@/prototipo/emprendedor/aliasEmprendedor'
import { pestanaInicial, pestanasDisponibles, rutaTiendaConPestana } from './tiendaPestanas'

describe('pestañas de «Tienda»', () => {
  it('con todo habilitado: Datos del negocio, Apariencia y Perfil, en ese orden', () => {
    expect(pestanasDisponibles({ negocio: true, apariencia: true })).toEqual(['negocio', 'apariencia', 'perfil'])
  })
  it('sin el interruptor de temas no hay pestaña Apariencia', () => {
    expect(pestanasDisponibles({ negocio: true, apariencia: false })).toEqual(['negocio', 'perfil'])
  })
  it('sin capacidad fiscal no hay Datos del negocio; Perfil lo ve todo miembro', () => {
    expect(pestanasDisponibles({ negocio: false, apariencia: false })).toEqual(['perfil'])
  })
  it('?tab= elige la pestaña si está disponible; si no, la primera', () => {
    const d = pestanasDisponibles({ negocio: true, apariencia: false })
    expect(pestanaInicial('perfil', d)).toBe('perfil')
    expect(pestanaInicial('apariencia', d)).toBe('negocio')
    expect(pestanaInicial('cualquier-cosa', d)).toBe('negocio')
    expect(pestanaInicial(null, d)).toBe('negocio')
  })
})

describe('rutas viejas hacia «Tienda»', () => {
  it('arma /apariencia?tab= sin dobles barras', () => {
    expect(rutaTiendaConPestana('/pyme', 'negocio')).toBe('/pyme/apariencia?tab=negocio')
    expect(rutaTiendaConPestana('/negocio-plus/', 'perfil')).toBe('/negocio-plus/apariencia?tab=perfil')
  })
  it('Emprendedor: /negocio y /perfil (alias) redirigen a la pestaña, el resto sigue bajo /opciones', () => {
    const destino = (p: string) => ALIAS_EMPRENDEDOR.find((a) => a.path === p)?.destino
    expect(destino('negocio')).toBe('/emprendedor/apariencia?tab=negocio')
    expect(destino('perfil')).toBe('/emprendedor/apariencia?tab=perfil')
    expect(destino('plan')).toBe('/emprendedor/opciones/plan')
  })
})
