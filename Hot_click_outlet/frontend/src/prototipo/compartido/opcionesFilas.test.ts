import { readFileSync } from 'node:fs'
import path from 'node:path'
import { describe, expect, it } from 'vitest'
import { filasOpciones, type BanderasOpciones } from './opcionesFilas'
import { filasOpcionesEmprendedor } from '../emprendedor/opcionesFilasEmprendedor'
import { PLAN_NEGOCIO_PLUS, PLAN_PYME, extrasPlan } from './plan'
import { puedeSegmento } from '@/utils/capacidades'
import { RUTA_PYME, RUTA_NEGOCIO_PLUS } from '@/utils/planPaths'

const APAGADAS: BanderasOpciones = { etiquetas: false, copiloto: false }
const ENCENDIDAS: BanderasOpciones = { etiquetas: true, copiloto: true }
const src = (rel: string) => readFileSync(path.resolve(__dirname, rel), 'utf8')
const ruteoSeller = src('./SellerRoutes.tsx') + src('../pyme/PymeRoutes.tsx') + src('../negocio-plus/NegocioPlusRoutes.tsx')
const ruteoEmp = src('../emprendedor/EmprendedorRoutes.tsx')

/** Segmentos del menú lateral PyME / Plus (`seg: 'x'` en SellerSidebar) más los extras de plan. */
const lateralSeller = (plan: typeof PLAN_PYME) => new Set([
  ...[...src('./sellerGrupos.ts').matchAll(/seg: '([a-z-]+)'/g)].map((m) => m[1]),
  ...extrasPlan(plan).map((e) => e.to),
])
/** Rutas relativas del menú lateral Emprendedor (`${RUTA_EMPRENDEDOR}/x` en EmprendedorSidebar). */
const lateralEmp = new Set(
  [...src('../emprendedor/EmprendedorSidebar.tsx').matchAll(/\$\{RUTA_EMPRENDEDOR\}(\/[a-z/-]+)`/g)].map((m) => m[1]),
)

const planes = [
  { plan: PLAN_PYME, base: RUTA_PYME },
  { plan: PLAN_NEGOCIO_PLUS, base: RUTA_NEGOCIO_PLUS },
]

describe('Opciones PyME / Negocio Plus', () => {
  it.each(planes)('no repite el menú lateral salvo marcado «solo móvil» ($base)', ({ plan }) => {
    const lateral = lateralSeller(plan)
    expect(lateral.has('bodegas') && lateral.has('recoleccion')).toBe(true)
    for (const banderas of [APAGADAS, ENCENDIDAS]) {
      for (const f of filasOpciones(extrasPlan(plan), banderas)) {
        const enLateral = lateral.has(f.seg)
        // Repetida en el lateral → debe estar oculta en escritorio; no repetida → no debe estarlo.
        expect(f.soloMovil === true, `${f.seg}`).toBe(enLateral)
      }
    }
  })

  it('ya no ofrece Recolección ni Telegram', () => {
    const segs = filasOpciones(extrasPlan(PLAN_PYME), ENCENDIDAS).map((f) => f.seg)
    expect(segs).not.toContain('recoleccion')
    expect(segs).not.toContain('telegram')
  })

  it('Consultas con Hot solo con el copiloto encendido; Etiquetas solo con su bandera', () => {
    const apagadas = filasOpciones([], APAGADAS).map((f) => f.seg)
    expect(apagadas).not.toContain('consultas')
    expect(apagadas).not.toContain('etiquetas')
    const encendidas = filasOpciones([], ENCENDIDAS).map((f) => f.seg)
    expect(encendidas).toEqual(expect.arrayContaining(['consultas', 'etiquetas']))
  })

  it('con el Asesor encendido, «Consultas con Hot» no se repite; el resto queda igual', () => {
    const sin = filasOpciones([], ENCENDIDAS).map((f) => f.seg)
    const con = filasOpciones([], { ...ENCENDIDAS, asesor: true }).map((f) => f.seg)
    expect(con).toEqual(sin.filter((s) => s !== 'consultas'))
    expect(filasOpciones([], { ...ENCENDIDAS, asesor: false }).map((f) => f.seg)).toEqual(sin)
  })

  it.each(planes)('cada fila resuelve a una ruta registrada ($base)', ({ plan }) => {
    for (const f of filasOpciones(extrasPlan(plan), ENCENDIDAS)) {
      expect(ruteoSeller, f.seg).toContain(`path="${f.seg}"`)
    }
  })

  it('con capacidades vacías no aparece nada restringido; sin capacidades (dueño antiguo) todo igual que antes', () => {
    const filas = filasOpciones(extrasPlan(PLAN_PYME), ENCENDIDAS)
    const vacias = filas.filter((f) => puedeSegmento([], f.seg)).map((f) => f.seg)
    expect(vacias).not.toContain('cobro')
    expect(vacias).not.toContain('plan')
    expect(vacias).not.toContain('equipo')
    expect(filas.filter((f) => puedeSegmento(null, f.seg))).toHaveLength(filas.length)
  })
})

describe('Opciones Emprendedor', () => {
  it('no repite el menú lateral salvo marcado «solo móvil»', () => {
    expect(lateralEmp.has('/opciones/bodegas') && lateralEmp.has('/recoleccion')).toBe(true)
    for (const banderas of [APAGADAS, ENCENDIDAS]) {
      for (const f of filasOpcionesEmprendedor(banderas)) {
        expect(f.soloMovil === true, f.to).toBe(lateralEmp.has(f.to))
      }
    }
  })

  it('ya no ofrece Recolección, Telegram ni Consultas con Hot (no funciona)', () => {
    const tos = filasOpcionesEmprendedor(ENCENDIDAS).map((f) => f.to)
    expect(tos).not.toContain('/recoleccion')
    expect(tos).not.toContain('/opciones/telegram')
    expect(tos).not.toContain('/opciones/consultas')
  })

  it('banderas apagadas ocultan Etiquetas', () => {
    const tos = filasOpcionesEmprendedor(APAGADAS).map((f) => f.to)
    expect(tos).not.toContain('/etiquetas')
    expect(filasOpcionesEmprendedor(ENCENDIDAS).map((f) => f.to)).toEqual(expect.arrayContaining(['/etiquetas']))
  })

  it('el lateral da entrada a Tienda y a Opciones, con «Inicio» primero', () => {
    expect(lateralEmp.has('/apariencia')).toBe(true)
    expect(lateralEmp.has('/opciones')).toBe(true)
    expect(src('../emprendedor/EmprendedorSidebar.tsx')).toMatch(/etiqueta: etiquetaInicio[\s\S]*etiqueta: 'Caja \(POS\)'/)
    expect(src('../emprendedor/EmprendedorSidebar.tsx')).toContain("t('nav.opciones')")
  })

  it('en escritorio cada función de Opciones tiene exactamente un camino (lateral u Opciones, no ambos)', () => {
    const funciones = new Set(['/opciones/notificaciones', '/opciones/cobro', '/opciones/ayuda', '/opciones/equipo', '/opciones/bodegas', '/opciones/plan', '/etiquetas'])
    const filas = filasOpcionesEmprendedor(ENCENDIDAS)
    for (const to of funciones) {
      const fila = filas.find((f) => f.to === to)
      expect(fila, to).toBeDefined()
      const enOpcionesEscritorio = fila!.soloMovil !== true
      const caminos = Number(lateralEmp.has(to)) + Number(enOpcionesEscritorio)
      expect(caminos, to).toBe(1)
    }
  })

  it('la etiqueta «Opciones» del lateral existe en es, en y pt', () => {
    for (const l of ['es', 'en', 'pt']) {
      const json = JSON.parse(src(`../../i18n/locales/${l}.json`)) as { nav: Record<string, string> }
      expect(json.nav.opciones, l).toBeTruthy()
    }
  })

  it('cada fila resuelve a una ruta registrada', () => {
    for (const f of filasOpcionesEmprendedor(ENCENDIDAS)) {
      const rel = f.to.replace(/^\//, '')
      expect(ruteoEmp, f.to).toContain(`path="${rel}"`)
    }
  })
})

describe('Tienda unificada: perfil, negocio y apariencia fuera de Opciones', () => {
  it('ninguna fila de Opciones repite Editar perfil, Datos de tu negocio ni Apariencia', () => {
    const segs = filasOpciones(extrasPlan(PLAN_PYME), ENCENDIDAS).map((f) => f.seg)
    for (const s of ['perfil', 'negocio', 'apariencia']) expect(segs).not.toContain(s)
    const tos = filasOpcionesEmprendedor(ENCENDIDAS).map((f) => f.to)
    for (const s of ['/opciones/perfil', '/opciones/negocio', '/apariencia']) expect(tos).not.toContain(s)
  })
})

describe('Telegram dentro de Notificaciones; rutas antiguas intactas', () => {
  it('las rutas de Telegram, Consultas y Recolección siguen registradas (enlaces y favoritos no se rompen)', () => {
    expect(ruteoSeller).toContain('path="telegram"')
    expect(ruteoSeller).toContain('path="consultas"')
    expect(ruteoSeller).toContain('path="recoleccion"')
    expect(ruteoEmp).toContain('path="opciones/telegram"')
    expect(ruteoEmp).toContain('path="opciones/consultas"')
    expect(ruteoEmp).toContain('path="recoleccion"')
  })

  it('Notificaciones enlaza a Telegram con la capacidad del dueño', () => {
    expect(src('./NotificacionesPage.tsx')).toContain("puedeSeg('telegram')")
    expect(src('../emprendedor/pages/NotificacionesPage.tsx')).toContain("puedeRuta('/opciones/telegram')")
  })
})
