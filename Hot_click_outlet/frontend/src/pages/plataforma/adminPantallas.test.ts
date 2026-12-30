import { readFileSync } from 'node:fs'
import { afterEach, describe, expect, it } from 'vitest'
import type { AxiosAdapter } from 'axios'
import api from '@/services/api'
import { facturaNegocioService, paginaFacturas } from '@/services/facturaNegocioService'
import { cargarMontosEnvioAdmin } from './montosEnvioAdmin'
import { puedeActivar } from './fichaAprobacion'
import { estadoPedido, eventoAcceso, filaPedidoCola, mensualidadPlan, textoPlan } from './textos'

/**
 * QA C-19, C-20, C-21 y C-22 (consola del administrador). Las respuestas pasan por el interceptor real de
 * `services/api.ts`: el servidor manda `ResponseDTO.success(mensaje, datos)` y el interceptor deja `response.data`
 * = `datos`. Así se escapó H-23: una prueba que simula `{ data: { data } }` pasa aunque la pantalla falle.
 */
const servidor = (datos: unknown): AxiosAdapter => (config) => Promise.resolve({
  status: 200,
  statusText: 'OK',
  data: { success: true, message: 'OK', data: datos, timestamp: '2026-12-12T07:31:46' },
  headers: {},
  config,
})

afterEach(() => { delete api.defaults.adapter })

describe('C-20: Reglas → Envíos lee los montos que manda el servidor', () => {
  it('con la respuesta real (AdminConfigEnvioController) devuelve los tres montos', async () => {
    api.defaults.adapter = servidor({ montoGamCrc: 4000, montoFueraGamCrc: 5500, montoRapidoCrc: 5000, montoMaximoCrc: 50000 })
    expect(await cargarMontosEnvioAdmin()).toEqual({ montoGamCrc: 4000, montoFueraGamCrc: 5500, montoRapidoCrc: 5000 })
  })

  it('si faltan montos devuelve null (la pantalla avisa que no se pudieron cargar)', async () => {
    api.defaults.adapter = servidor({ montoGamCrc: 4000 })
    expect(await cargarMontosEnvioAdmin()).toBeNull()
  })
})

describe('C-21: Facturas de negocios deja de cargar para siempre', () => {
  it('la página real (`contenido: []`) se lee como página vacía, no como null', async () => {
    api.defaults.adapter = servidor({ contenido: [], pagina: 0, totalPaginas: 0, total: 0 })
    const pagina = paginaFacturas(await facturaNegocioService.listar({}))
    expect(pagina).toEqual({ contenido: [], pagina: 0, totalPaginas: 0, total: 0 })
  })

  it('con facturas trae el contenido', async () => {
    api.defaults.adapter = servidor({ contenido: [{ id: 7, estado: 'PENDIENTE', nombreNegocio: 'Casa Luna' }], pagina: 0, totalPaginas: 1, total: 1 })
    const pagina = paginaFacturas(await facturaNegocioService.listar({}))
    expect(pagina.total).toBe(1)
    expect(pagina.contenido[0].nombreNegocio).toBe('Casa Luna')
  })

  it('sin filtros y sin facturas dice «Todavía no hay facturas»', () => {
    const src = readFileSync(new URL('./FacturasNegociosPlataforma.tsx', import.meta.url), 'utf8')
    expect(src).toContain('Todavía no hay facturas.')
  })
})

describe('C-19: Pedidos y códigos legibles en la consola', () => {
  it('una fila de la cola (como la manda /pedidos/pendientes) se lee con número, fecha es-CR, estado y ₡', async () => {
    api.defaults.adapter = servidor([
      { id: 50, numeroPedido: 'HC-2026-0050', fechaPedido: '2026-12-12T07:31:46.637189', estadoPedido: 'PENDIENTE', totalPedido: 20500 },
    ])
    const { data } = await api.get('/pedidos/pendientes')
    const vista = filaPedidoCola((data as Record<string, unknown>[])[0])
    expect(vista.titulo).toBe('Pedido HC-2026-0050')
    expect(vista.estado).toBe('Pago pendiente')
    expect(vista.monto).toBe('₡20.500')
    expect(vista.fecha).not.toContain('T07:31')
    expect(vista.fecha).toMatch(/2026/)
  })

  it('estados, planes y eventos de acceso en español', () => {
    expect(estadoPedido('LISTO_RETIRO')).toBe('Listo para retirar')
    expect(estadoPedido('OTRO_ESTADO')).toBe('Otro estado')
    expect(estadoPedido('')).toBe('—')
    expect(textoPlan('NEGOCIO_PLUS')).toBe('Negocio Plus')
    expect(eventoAcceso('LOGIN_SUCCESS')).toBe('Inicio de sesión')
    expect(eventoAcceso('TOKEN_EXPIRED')).toBe('Sesión vencida')
    expect(eventoAcceso('RATE_LIMIT_TRIGGERED')).toBe('Demasiados intentos')
  })

  it('las pantallas usan las etiquetas (Pedidos, detalle, IA, Quincena y Acceso)', () => {
    const leer = (f: string) => readFileSync(new URL(`./${f}`, import.meta.url), 'utf8')
    expect(leer('PedidosPlataforma.tsx')).toContain('filaPedidoCola(fila)')
    expect(leer('PedidoDetalle.tsx')).toContain('estadoPedido(texto(fila.estado))')
    expect(leer('IaPlataforma.tsx')).toContain('textoPlan(texto(fila.plan')
    expect(leer('DineroPlataforma.tsx')).toContain('textoPlan(texto(fila.plan')
    expect(leer('SeguridadPlataforma.tsx')).toContain('eventoAcceso(tipo)')
  })
})

describe('C-22: «Activar» no reenvía la aprobación a un negocio activo', () => {
  it('solo se puede activar si no está ACTIVO', () => {
    expect(puedeActivar('ACTIVO')).toBe(false)
    expect(puedeActivar('activo')).toBe(false)
    expect(puedeActivar('SUSPENDIDO')).toBe(true)
    expect(puedeActivar('INACTIVO')).toBe(true)
    expect(puedeActivar('PENDIENTE_APROBACION')).toBe(true)
  })

  it('la ficha deshabilita el botón y confirma con la hoja propia, no con confirm()', () => {
    const src = readFileSync(new URL('./FichaTienda.tsx', import.meta.url), 'utf8')
    expect(src).toContain('disabled={ocupado || !activable}')
    expect(src).not.toContain('globalThis.confirm(')
    expect(src).toContain('<HojaConfirmacion')
  })
})

describe('F3a-001: Reglas > Planes muestra el precio vigente, no los colones heredados', () => {
  it('usa precioUsd con la moneda del backend e ignora precioMensual', () => {
    expect(mensualidadPlan({ nombre: 'EMPRENDEDOR', precioUsd: 9, moneda: 'USD', precioMensual: 0 })).toBe('US$9/mes')
    expect(mensualidadPlan({ nombre: 'PYME', precioUsd: 24, moneda: 'USD', precioMensual: 12900 })).toBe('US$24/mes')
    expect(mensualidadPlan({ nombre: 'NEGOCIO_PLUS', precioUsd: 49, moneda: 'USD', precioMensual: 28900 })).toBe('US$49/mes')
  })
  it('con moneda CRC muestra colones y sin monto no inventa nada', () => {
    expect(mensualidadPlan({ precioUsd: 12900, moneda: 'CRC' })).toBe('₡12.900/mes')
    expect(mensualidadPlan({ precioMensual: 12900 })).toBe('—')
  })
})
