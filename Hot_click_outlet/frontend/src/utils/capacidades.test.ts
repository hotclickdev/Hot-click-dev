import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import {
  CAPACIDAD_POR_SEGMENTO, SEGMENTO_DINERO_Y_PLAN, SEGMENTOS_PARA_TODOS, primerSegmento, puede, puedeSegmento,
  segmentoBajoBase,
} from './capacidades'

// Lo que manda el servidor (CapacidadesEquipo) para cada rol.
const EMPLEADO = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar']
const ADMIN_EQUIPO = [...EMPLEADO, 'visibilidad']
const LECTOR = ['pedidos', 'productos', 'stock', 'clientes']
const DUENO = [
  'pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar', 'visibilidad', 'panel', 'reportes.costos', 'plan',
  'dinero', 'fiscal', 'equipo', 'sucursales', 'publicidad', 'importar', 'ia', 'borrar-datos',
]

const SOLO_DUENO = ['plan', 'cobro', 'equipo', 'sucursales', 'negocio', 'reportes', 'telegram', 'apariencia']
const OPERACION = ['pos', 'pedidos', 'recoleccion', 'encargos', 'productos', 'bodegas']
const PARA_TODOS = ['', 'opciones', 'perfil', 'notificaciones', 'ayuda', 'consultas']

describe('menú por capacidad (Dueño + Empleado)', () => {
  it('Empleado: no ve Tu plan, Mi dinero, Equipo, Sucursales, Datos del negocio, Reportes con costos ni Telegram', () => {
    for (const seg of SOLO_DUENO) expect(puedeSegmento(EMPLEADO, seg), seg).toBe(false)
    expect(puedeSegmento(EMPLEADO, 'tienda')).toBe(false)
  })

  it('Apariencia es solo del dueño: el servidor da 403 al ADMIN de equipo', () => {
    expect(puedeSegmento(ADMIN_EQUIPO, 'apariencia')).toBe(false)
    expect(puedeSegmento(DUENO, 'apariencia')).toBe(true)
  })

  it('Empleado: ve la operación diaria y lo de todos', () => {
    for (const seg of [...OPERACION, ...PARA_TODOS]) expect(puedeSegmento(EMPLEADO, seg), seg).toBe(true)
  })

  it('Dueño ve todo', () => {
    for (const seg of [...SOLO_DUENO, ...OPERACION, ...PARA_TODOS, 'tienda']) {
      expect(puedeSegmento(DUENO, seg), seg).toBe(true)
    }
  })

  it('sin capacidades (dueño antiguo o sesión vieja) no se recorta nada', () => {
    for (const seg of Object.keys(CAPACIDAD_POR_SEGMENTO)) expect(puedeSegmento(null, seg), seg).toBe(true)
    expect(puede(undefined, 'plan')).toBe(true)
  })

  it('ADMIN de equipo ve Tienda (visibilidad) pero nada del dueño; LECTOR no ve la caja', () => {
    expect(puedeSegmento(ADMIN_EQUIPO, 'tienda')).toBe(true)
    for (const seg of SOLO_DUENO) expect(puedeSegmento(ADMIN_EQUIPO, seg), seg).toBe(false)
    expect(puedeSegmento(LECTOR, 'pos')).toBe(false)
    expect(puedeSegmento(LECTOR, 'pedidos')).toBe(true)
  })

  it('lista vacía (rol desconocido) solo deja lo de todos', () => {
    for (const seg of [...SOLO_DUENO, ...OPERACION]) expect(puedeSegmento([], seg), seg).toBe(false)
    for (const seg of PARA_TODOS) expect(puedeSegmento([], seg), seg).toBe(true)
  })

  it('subrutas usan su primer segmento (guard de URL escrita a mano)', () => {
    expect(primerSegmento('cobro/nuevo')).toBe('cobro')
    expect(segmentoBajoBase('/pyme/cobro/nuevo', '/pyme')).toBe('cobro')
    expect(segmentoBajoBase('/negocio-plus/plan/actualizado', '/negocio-plus')).toBe('plan')
    expect(segmentoBajoBase('/pyme', '/pyme')).toBe('')
    expect(segmentoBajoBase('/otra/plan', '/pyme')).toBe('')
    expect(puedeSegmento(EMPLEADO, segmentoBajoBase('/pyme/plan', '/pyme'))).toBe(false)
  })
})

describe('cada ruta del panel declara su permiso', () => {
  // El Emprendedor anida la cuenta en `opciones/`: igual que `segmentoEmprendedor`, se quita antes de medir.
  const ARCHIVOS: ReadonlyArray<{ archivo: string; anidaEnOpciones?: boolean }> = [
    { archivo: '../prototipo/compartido/SellerRoutes.tsx' },
    { archivo: '../prototipo/emprendedor/EmprendedorRoutes.tsx', anidaEnOpciones: true },
    { archivo: '../prototipo/pyme/PymeRoutes.tsx' },
    { archivo: '../prototipo/negocio-plus/NegocioPlusRoutes.tsx' },
  ]

  it('cada path está en CAPACIDAD_POR_SEGMENTO, en SEGMENTOS_PARA_TODOS o es dinero-y-plan', () => {
    for (const { archivo, anidaEnOpciones } of ARCHIVOS) {
      const fuente = readFileSync(new URL(archivo, import.meta.url), 'utf8')
      for (const path of [...fuente.matchAll(/path="([^"]+)"/g)].map((m) => m[1])) {
        if (path === '*' || path === 'login' || path === 'registro') continue
        const sinOpciones = anidaEnOpciones ? path.replace(/^opciones\//, '') : path
        const seg = primerSegmento(sinOpciones)
        const clasificada = seg in CAPACIDAD_POR_SEGMENTO || SEGMENTOS_PARA_TODOS.includes(seg) || seg === SEGMENTO_DINERO_Y_PLAN
        expect(clasificada, `${archivo}: la ruta "${path}" no declara permiso (segmento "${seg}")`).toBe(true)
      }
    }
  })
})
