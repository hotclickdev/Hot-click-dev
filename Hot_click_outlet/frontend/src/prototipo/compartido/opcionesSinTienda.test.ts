import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

/** «Editar perfil», «Datos de tu negocio» y «Apariencia» viven en la pantalla «Tienda» del menú lateral, no en Opciones. */
describe('Opciones sin las filas de Tienda', () => {
  it.each([
    ['PYME / Negocio Plus', './OpcionesPage.tsx'],
    ['Emprendedor', '../emprendedor/pages/OpcionesPage.tsx'],
  ])('%s no lista perfil, negocio ni apariencia', (_n, ruta) => {
    const src = leer(ruta)
    expect(src).not.toMatch(/seg: 'perfil'|seg: 'negocio'|seg: 'apariencia'/)
    expect(src).not.toMatch(/'\/opciones\/perfil'|'\/opciones\/negocio'|'\/apariencia'/)
    expect(src).not.toContain('seller-opciones-negocio')
  })
  it('las rutas viejas redirigen a /apariencia?tab= (PYME/Plus y Emprendedor)', () => {
    const seller = leer('./SellerRoutes.tsx')
    expect(seller).toMatch(/path="negocio" element=\{<Navigate to=\{rutaTiendaConPestana\(ruta\(\), 'negocio'\)\}/)
    expect(seller).toMatch(/path="perfil" element=\{<Navigate to=\{rutaTiendaConPestana\(ruta\(\), 'perfil'\)\}/)
    expect(seller).toMatch(/path="apariencia" element=\{page\(TiendaPage\)\}/)
    const emp = leer('../emprendedor/EmprendedorRoutes.tsx')
    expect(emp).toMatch(/path="opciones\/negocio" element=\{<Navigate/)
    expect(emp).toMatch(/path="opciones\/perfil" element=\{<Navigate/)
    expect(emp).toMatch(/path="apariencia" element=\{page\(TiendaPage\)\}/)
  })
})
