import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { ALIAS_EMPRENDEDOR } from '@/prototipo/emprendedor/aliasEmprendedor'
import { pestanaInicial, pestanasDisponibles, rutaTiendaConPestana } from './tiendaPestanas'

describe('pestañas de «Tienda»', () => {
  it('con todo habilitado: solo Datos del negocio y Apariencia (Perfil se fundió en Datos del negocio)', () => {
    expect(pestanasDisponibles({ negocio: true, apariencia: true })).toEqual(['negocio', 'apariencia'])
  })
  it('sin el interruptor de temas queda una sola pestaña: Datos del negocio', () => {
    expect(pestanasDisponibles({ negocio: true, apariencia: false })).toEqual(['negocio'])
  })
  it('sin capacidad fiscal no hay Datos del negocio: «Perfil» queda para editar el nombre', () => {
    expect(pestanasDisponibles({ negocio: false, apariencia: false })).toEqual(['perfil'])
    expect(pestanasDisponibles({ negocio: false, apariencia: true })).toEqual(['apariencia', 'perfil'])
  })
  it('?tab= elige la pestaña si está disponible; si no, la primera', () => {
    const d = pestanasDisponibles({ negocio: true, apariencia: false })
    expect(pestanaInicial('apariencia', d)).toBe('negocio')
    expect(pestanaInicial('cualquier-cosa', d)).toBe('negocio')
    expect(pestanaInicial(null, d)).toBe('negocio')
  })
  it('alias ?tab=perfil lleva a Datos del negocio (sección «Tú») cuando existe', () => {
    expect(pestanaInicial('perfil', pestanasDisponibles({ negocio: true, apariencia: true }))).toBe('negocio')
    expect(pestanaInicial('perfil', pestanasDisponibles({ negocio: false, apariencia: true }))).toBe('perfil')
  })
})

describe('sin campos ni enlaces repetidos', () => {
  const leer = (r: string) => readFileSync(new URL(r, import.meta.url), 'utf8')
  it('la pantalla tiene un solo enlace a la tienda y ninguno «en el panel»', () => {
    const src = leer('./TiendaPage.tsx')
    expect(src).not.toContain('verEnPanel')
    expect(src.match(/verTiendaPublica/g)).toHaveLength(1)
    // la Apariencia incrustada no repite el enlace del encabezado
    expect(leer('./AparienciaTiendaPage.tsx')).toMatch(/\{!incrustada && \(\s*<div className="mt-3 flex/)
  })
  it('con Apariencia, Datos del negocio no pide logo, banner ni estilo; el nombre del negocio no está en Apariencia', () => {
    const neg = leer('../../prototipo/compartido/DatosNegocioPage.tsx')
    expect(neg).toContain('{!sinApariencia ? <Archivo etiqueta="Logo del negocio"')
    expect(neg).toContain('{!sinApariencia ? <Archivo etiqueta="Banner de portada"')
    expect(neg).toContain('v2 && !sinApariencia ?')
    expect(neg).toContain('v2 && !sinApariencia ? {')
    expect(leer('./AparienciaTiendaPage.tsx')).toContain('sinNombre={incrustada}')
  })
  it('el nombre de la persona es una sección de Datos del negocio, no otro formulario', () => {
    const src = leer('./TiendaPage.tsx')
    expect(src).toMatch(/<DatosNegocioPage[^>]*conPersona/)
    expect(leer('../../prototipo/compartido/DatosNegocioPage.tsx')).toContain("'responsable'")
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
    expect(destino('plan')).toBe('/emprendedor/dinero-y-plan?tab=plan')
  })
})
