import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { filasOpciones } from '@/prototipo/compartido/opcionesFilas'
import { filasOpcionesEmprendedor } from '@/prototipo/emprendedor/opcionesFilasEmprendedor'
import { puedeSegmento } from '@/utils/capacidades'
import { pestanaDeRutaVieja, pestanaInicial, pestanasDisponibles, rutaCuentaConPestana } from './cuentaPlanPestanas'

const leer = (r: string) => readFileSync(new URL(r, import.meta.url), 'utf8')

describe('pestañas de «Mi dinero y plan»', () => {
  it('el dueño ve cobros, facturas y plan, en ese orden', () => {
    expect(pestanasDisponibles({ dinero: true, plan: true })).toEqual(['cobro', 'factura', 'pedidos', 'plan'])
  })
  it('cada pestaña sigue exigiendo su capacidad de antes (dinero o plan)', () => {
    expect(pestanasDisponibles({ dinero: true, plan: false })).toEqual(['cobro', 'factura', 'pedidos'])
    expect(pestanasDisponibles({ dinero: false, plan: true })).toEqual(['plan'])
    expect(pestanasDisponibles({ dinero: false, plan: false })).toEqual([])
  })
  it('?tab= elige la pestaña si está disponible; si no, la primera', () => {
    const d = pestanasDisponibles({ dinero: false, plan: true })
    expect(pestanaInicial('cobro', d)).toBe('plan')
    expect(pestanaInicial('factura', pestanasDisponibles({ dinero: true, plan: true }))).toBe('factura')
    expect(pestanaInicial('raro', pestanasDisponibles({ dinero: true, plan: true }))).toBe('cobro')
    expect(pestanaInicial(null, pestanasDisponibles({ dinero: true, plan: true }))).toBe('cobro')
  })
})

describe('rutas viejas hacia «Mi dinero y plan»', () => {
  it('arma /dinero-y-plan?tab= sin dobles barras y conserva otros parámetros', () => {
    expect(rutaCuentaConPestana('/pyme', 'cobro')).toBe('/pyme/dinero-y-plan?tab=cobro')
    expect(rutaCuentaConPestana('/negocio-plus/', 'plan', new URLSearchParams('plan=PYME'))).toBe('/negocio-plus/dinero-y-plan?plan=PYME&tab=plan')
  })
  it('/cobro abre cobros (o la factura si el enlace traía ?tab=) y /plan abre Plan', () => {
    expect(pestanaDeRutaVieja('cobro', new URLSearchParams(''))).toBe('cobro')
    expect(pestanaDeRutaVieja('cobro', new URLSearchParams('tab=factura'))).toBe('factura')
    expect(pestanaDeRutaVieja('cobro', new URLSearchParams('tab=pedidos'))).toBe('pedidos')
    expect(pestanaDeRutaVieja('cobro', new URLSearchParams('tab=otra'))).toBe('cobro')
    expect(pestanaDeRutaVieja('plan', new URLSearchParams('plan=PYME'))).toBe('plan')
  })
  it('los dos paneles conservan las rutas viejas como redirecciones (con replace)', () => {
    const seller = leer('../../prototipo/compartido/SellerRoutes.tsx')
    expect(seller).toMatch(/path="cobro" element=\{<RedirigirCuentaPlan base=\{ruta\(\)\} origen="cobro"/)
    expect(seller).toMatch(/path="plan" element=\{<RedirigirCuentaPlan base=\{ruta\(\)\} origen="plan"/)
    expect(seller).toContain('path="dinero-y-plan"')
    const emp = leer('../../prototipo/emprendedor/EmprendedorRoutes.tsx')
    expect(emp).toMatch(/path="opciones\/cobro" element=\{<RedirigirCuentaPlan/)
    expect(emp).toMatch(/path="opciones\/plan" element=\{<RedirigirCuentaPlan/)
    expect(emp).toContain('path="dinero-y-plan"')
    expect(leer('./RedirigirCuentaPlan.tsx')).toContain('replace')
  })
})

describe('permisos: sin permisos nuevos', () => {
  it('entra quien tenga dinero o plan; sin ninguna, no', () => {
    expect(puedeSegmento(['dinero'], 'dinero-y-plan')).toBe(true)
    expect(puedeSegmento(['plan'], 'dinero-y-plan')).toBe(true)
    expect(puedeSegmento(['pos', 'pedidos'], 'dinero-y-plan')).toBe(false)
    expect(puedeSegmento(null, 'dinero-y-plan')).toBe(true)
  })
  it('las pantallas de paso (agregar cobro, plan actualizado) siguen con su capacidad', () => {
    expect(puedeSegmento(['plan'], 'cobro/nuevo')).toBe(false)
    expect(puedeSegmento(['dinero'], 'plan/actualizado')).toBe(false)
  })
})

describe('sin entradas ni campos repetidos', () => {
  it('los menús ofrecen una sola entrada y ya no «Mi dinero» ni «Tu plan» por separado', () => {
    const segs = filasOpciones([], { etiquetas: true, copiloto: true }).map((f) => f.seg)
    expect(segs.filter((s) => s === 'dinero-y-plan')).toHaveLength(1)
    expect(segs).not.toContain('cobro')
    expect(segs).not.toContain('plan')
    const emp = filasOpcionesEmprendedor({ etiquetas: true }).map((f) => f.to)
    expect(emp.filter((t) => t === '/dinero-y-plan')).toHaveLength(1)
    expect(emp).not.toContain('/opciones/cobro')
    expect(emp).not.toContain('/opciones/plan')
    const lateral = leer('../../prototipo/compartido/sellerGrupos.ts')
    expect(lateral.match(/seg: 'dinero-y-plan'/g)).toHaveLength(1)
    expect(lateral).not.toMatch(/seg: '(cobro|plan)'/)
    const lateralEmp = leer('../../prototipo/emprendedor/EmprendedorSidebar.tsx')
    expect(lateralEmp.match(/dinero-y-plan/g)).toHaveLength(1)
    expect(lateralEmp).not.toMatch(/opciones\/(cobro|plan)`/)
  })
  it('la pantalla monta cada panel una sola vez y no repite el título de la pestaña como otro enlace', () => {
    const src = leer('./CuentaPlanPage.tsx')
    for (const panel of ['MetodosCobroPanel', 'FacturaHotclickPanel', 'FacturaPedidosPanel', 'CompararPlanesVista']) {
      expect(src.match(new RegExp(`<${panel}\\b`, 'g')), panel).toHaveLength(1)
    }
    expect(src.match(/cuentaPlan\.titulo/g)).toHaveLength(1)
    expect(src).toContain('<BarraPestanas')
    const barra = leer('../../components/ui/BarraPestanas.tsx')
    expect(barra).toContain('role="tablist"')
    expect(barra).toContain("e.key === 'ArrowRight'")
  })
  it('los textos de la pantalla existen en es, en y pt', () => {
    for (const l of ['es', 'en', 'pt']) {
      const j = JSON.parse(leer(`../../i18n/locales/${l}.json`)) as {
        cuentaPlan: { titulo: string; pestanas: Record<string, string> }
        admin: { vendedor: { opciones: { filas: Record<string, string> } } }
      }
      expect(j.cuentaPlan.titulo, l).toBeTruthy()
      for (const p of ['etiqueta', 'cobro', 'factura', 'pedidos', 'plan']) expect(j.cuentaPlan.pestanas[p], `${l}.${p}`).toBeTruthy()
      expect(j.admin.vendedor.opciones.filas['dinero-y-plan'], l).toBeTruthy()
    }
  })
})
