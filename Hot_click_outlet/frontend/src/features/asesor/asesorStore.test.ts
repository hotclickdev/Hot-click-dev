import { beforeEach, describe, expect, it, vi } from 'vitest'
import api from '@/services/api'
import useAsesorStore from './asesorStore'
import { RUTAS_ASESOR, cuotaAgotada } from './asesorApi'

vi.mock('@/services/api', () => ({ default: { get: vi.fn() } }))
vi.mock('@/store/authStore', () => ({ default: { getState: () => ({ token: 'token-de-prueba' }) } }))

const get = vi.mocked(api.get)
const pedir = vi.fn()
const s = () => useAsesorStore.getState()
const respuesta = (cuerpo: string, status = 200) => new Response(cuerpo, { status })
const OK = 'event:paso\ndata:{"texto":"Revisando tu inventario…"}\n\nevent:delta\ndata:{"text":"Te quedan "}\n\nevent:delta\ndata:{"text":"2."}\n\nevent:done\ndata:{}\n\n'
const ERROR = 'event:error\ndata:{"error":"Hot no puede responder ahora."}\n\n'

let uso: unknown = { habilitado: true, limite: 80, llamadas: 3 }
let sesion = 0

beforeEach(() => {
  uso = { habilitado: true, limite: 80, llamadas: 3 }
  get.mockReset()
  get.mockImplementation((url: string) => Promise.resolve({ data: url === RUTAS_ASESOR.historial ? [] : uso }))
  pedir.mockReset()
  vi.stubGlobal('fetch', pedir)
  s().cerrar()
  s().asegurarSesion(`prueba-${++sesion}`)
})

describe('asesorStore', () => {
  it('nace cerrado y sin pedir nada; abrir tampoco llama a la red por sí solo', () => {
    expect(s().abierto).toBe(false)
    s().abrir()
    expect(s().abierto).toBe(true)
    expect(get).not.toHaveBeenCalled()
    expect(pedir).not.toHaveBeenCalled()
  })

  it('carga uso e historial una sola vez por sesión', async () => {
    get.mockImplementation((url: string) => Promise.resolve({ data: url === RUTAS_ASESOR.historial ? [{ rol: 'user', contenido: 'Hola' }, { rol: 'assistant', contenido: 'Buenas' }] : uso }))
    await s().cargarInicio()
    await s().cargarInicio()
    expect(get).toHaveBeenCalledTimes(2)
    expect(s().mensajes.map((m) => [m.rol, m.texto])).toEqual([['user', 'Hola'], ['assistant', 'Buenas']])
  })

  it('junta la respuesta en un solo mensaje y manda el token de la sesión', async () => {
    pedir.mockResolvedValue(respuesta(OK))
    await s().enviar('  ¿Qué se agota? ')
    expect(s().mensajes.map((m) => m.texto)).toEqual(['¿Qué se agota?', 'Te quedan 2.'])
    expect(s().enviando).toBe(false)
    const [url, opciones] = pedir.mock.calls[0] as [string, RequestInit]
    expect(url).toBe(`/api${RUTAS_ASESOR.chat}`)
    expect(opciones.body).toBe('{"message":"¿Qué se agota?"}')
    expect((opciones.headers as Record<string, string>).Authorization).toBe('Bearer token-de-prueba')
  })

  it('un rechazo por tema queda marcado y no cuenta como fallo', async () => {
    pedir.mockResolvedValue(respuesta('event:tema\ndata:{"veredicto":"FUERA"}\n\nevent:delta\ndata:{"text":"De eso no te puedo ayudar."}\n\nevent:done\ndata:{}\n\n'))
    await s().enviar('¿Quién ganó?')
    expect(s().mensajes.at(-1)?.tipo).toBe('tema')
    expect(s().fallos).toBe(0)
  })

  it('tras dos fallos seguidos ofrece soporte con la última pregunta; un éxito reinicia la cuenta', async () => {
    pedir.mockImplementation(() => Promise.resolve(respuesta(ERROR)))
    await s().enviar('No abre mi factura')
    expect(s().soporteAbierto).toBe(false)
    const error = s().mensajes.at(-1)!
    expect(error).toMatchObject({ tipo: 'error', texto: 'Hot no puede responder ahora.', pregunta: 'No abre mi factura' })
    await s().reintentar(error.id)
    expect(s().soporteAbierto).toBe(true)
    expect(s().resumenSoporte).toBe('No abre mi factura')
    expect(s().mensajes.filter((m) => m.tipo === 'error')).toHaveLength(1)
    pedir.mockResolvedValue(respuesta(OK))
    await s().enviar('Otra')
    expect(s().fallos).toBe(0)
  })

  it('sin red avisa del corte; un corte después de «done» conserva la respuesta', async () => {
    pedir.mockRejectedValue(new TypeError('Failed to fetch'))
    await s().enviar('Hola')
    expect(s().mensajes.at(-1)).toMatchObject({ tipo: 'error', motivo: 'conexion' })

    let enviado = false
    pedir.mockResolvedValue(new Response(new ReadableStream({
      pull(c) {
        if (enviado) { c.error(new TypeError('network error')); return }
        enviado = true
        c.enqueue(new TextEncoder().encode(OK))
      },
    })))
    await s().enviar('Hola otra vez')
    expect(s().mensajes.at(-1)).toMatchObject({ tipo: 'normal', texto: 'Te quedan 2.' })
  })

  it('con el token vencido (401) lo renueva y reintenta una vez', async () => {
    pedir.mockResolvedValueOnce(respuesta('', 401)).mockResolvedValueOnce(respuesta(OK))
    await s().enviar('Hola')
    expect(pedir).toHaveBeenCalledTimes(2)
    expect(s().mensajes.at(-1)?.texto).toBe('Te quedan 2.')
  })

  it('sin cupo no manda la pregunta, y agotarlo no ofrece soporte', async () => {
    pedir.mockImplementation(() => Promise.resolve(respuesta(ERROR)))
    uso = { habilitado: true, limite: 80, llamadas: 80 }
    await s().enviar('Una')
    expect(s().fallos).toBe(0)
    expect(s().soporteAbierto).toBe(false)
    await s().enviar('Dos')
    expect(pedir).toHaveBeenCalledTimes(1)
  })

  it('pedir una persona ofrece soporte sin gastar consulta', async () => {
    await s().enviar('Quiero hablar con una persona')
    expect(pedir).not.toHaveBeenCalled()
    expect(s().soporteAbierto).toBe(true)
    expect(s().resumenSoporte).toBe('')
  })

  it('el segundo «No me ayudó» ofrece soporte; crear el caso cierra la tarjeta y lo confirma', () => {
    s().noAyudo()
    expect(s().soporteAbierto).toBe(false)
    s().noAyudo()
    expect(s().soporteAbierto).toBe(true)
    s().casoCreado('1284')
    expect(s().soporteAbierto).toBe(false)
    expect(s().mensajes.at(-1)).toMatchObject({ tipo: 'caso', texto: '1284' })
  })

  it('«Parar» corta la respuesta y deja preguntar de nuevo', async () => {
    pedir.mockImplementation((_u: string, o: RequestInit) => new Promise((_r, rechazar) => {
      o.signal?.addEventListener('abort', () => rechazar(new DOMException('x', 'AbortError')))
    }))
    const enCurso = s().enviar('Hola')
    expect(s().enviando).toBe(true)
    s().parar()
    await enCurso
    expect(s().enviando).toBe(false)
    expect(s().mensajes.at(-1)?.tipo).toBe('detenida')
  })

  it('al cambiar de usuario o negocio borra la conversación', async () => {
    pedir.mockResolvedValue(respuesta(OK))
    s().abrir()
    await s().enviar('Hola')
    s().asegurarSesion('otro:2')
    expect(s().mensajes).toEqual([])
    expect(s().abierto).toBe(false)
  })
})

describe('cuotaAgotada', () => {
  it('distingue ilimitado, con cupo, agotado y plan sin consultas', () => {
    expect(cuotaAgotada(null)).toBe(false)
    expect(cuotaAgotada({ habilitado: true, limite: -1, llamadas: 900 })).toBe(false)
    expect(cuotaAgotada({ habilitado: true, limite: 80, llamadas: 79 })).toBe(false)
    expect(cuotaAgotada({ habilitado: true, limite: 80, llamadas: 80 })).toBe(true)
    expect(cuotaAgotada({ habilitado: false, limite: 0, llamadas: 0 })).toBe(true)
  })
})
