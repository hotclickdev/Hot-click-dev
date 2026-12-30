import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { destinoCajaAcceso } from '@/app/CajaShell'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const leer = (ruta: string) => readFileSync(resolve(src, ruta), 'utf8')

const OPERACION = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar']

/** El acceso a la caja exige el permiso `pos` del equipo, no solo el rol. */
describe('destinoCajaAcceso', () => {
  it('el empleado con permiso entra', () => {
    expect(destinoCajaAcceso({ rol: 'EMPRENDEDOR', capacidades: OPERACION, inicioPanel: '/pyme' })).toBeNull()
    expect(destinoCajaAcceso({ rol: 'CAJERO', capacidades: ['pos'], inicioPanel: '/caja' })).toBeNull()
  })

  it('el empleado sin permiso vuelve al inicio de su panel', () => {
    expect(destinoCajaAcceso({ rol: 'EMPRENDEDOR', capacidades: ['pedidos', 'productos'], inicioPanel: '/pyme' })).toBe('/pyme')
    expect(destinoCajaAcceso({ rol: 'EMPRENDEDOR', capacidades: [], inicioPanel: '/emprendedor' })).toBe('/emprendedor')
  })

  it('el dueño (capacidades null) entra como antes', () => {
    expect(destinoCajaAcceso({ rol: 'EMPRENDEDOR', capacidades: null, inicioPanel: '/emprendedor' })).toBeNull()
  })

  it('el rol de caja sin permiso no cae en un ciclo: va al destino que usa routeGuards', () => {
    expect(destinoCajaAcceso({ rol: 'CAJERO', capacidades: [], inicioPanel: '/caja' })).toBe('/')
  })

  it('administración y la plataforma siguen como antes', () => {
    expect(destinoCajaAcceso({ rol: 'ADMIN', capacidades: OPERACION, inicioPanel: '/admin' })).toBe('/admin')
    expect(destinoCajaAcceso({ rol: 'USUARIO_FINAL', capacidades: null, inicioPanel: '/' })).toBe('/')
  })

  it('mientras la sesión carga no redirige', () => {
    const fuente = leer('app/CajaShell.tsx')
    expect(fuente).toContain('if (esperando) return <SpinnerCaja />')
  })
})
