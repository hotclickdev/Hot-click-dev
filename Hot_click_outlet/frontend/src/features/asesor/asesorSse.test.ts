import { describe, expect, it } from 'vitest'
import { crearLectorSse } from './asesorSse'

describe('crearLectorSse', () => {
  it('lee lo que ya manda el copiloto: ping, delta y done', () => {
    const l = crearLectorSse()
    expect(l.agregar(':ping\nevent:ping\ndata:{}\n\nevent:delta\ndata:{"text":"Hola "}\n\ndata: {"text":"Marta"}\n\nevent:done\ndata:{}\n\n')).toEqual([
      { tipo: 'delta', texto: 'Hola ' }, { tipo: 'delta', texto: 'Marta' }, { tipo: 'fin' },
    ])
  })

  it('un evento partido en varios trozos se entrega una sola vez, completo', () => {
    const l = crearLectorSse()
    expect(l.agregar('event:pa')).toEqual([])
    expect(l.agregar('so\ndata:{"texto":"Revisando tu inventario…"}')).toEqual([])
    expect(l.agregar('\n\n')).toEqual([{ tipo: 'paso', texto: 'Revisando tu inventario…' }])
    expect(l.cerrar()).toEqual([])
  })

  it('lee tema, acción y cifras; descarta lo incompleto', () => {
    const l = crearLectorSse()
    expect(l.agregar([
      'event:tema\ndata:{"veredicto":"FUERA","bloqueado":false}',
      'event:accion\ndata:{"tipo":"abrir_pantalla","pantalla":"pedidos","etiqueta":"Abrir Pedidos"}',
      'event:accion\ndata:{"tipo":"borrar_todo","pantalla":"pedidos","etiqueta":"X"}',
      'event:cifras\ndata:{"cifras":[{"valor":2,"etiqueta":"pedidos"},{"valor":"","etiqueta":"nada"}]}',
      'event:cifras\ndata:{"cifras":"x"}',
    ].join('\n\n') + '\n\n')).toEqual([
      { tipo: 'tema' },
      { tipo: 'accion', accion: { pantalla: 'pedidos', etiqueta: 'Abrir Pedidos' } },
      { tipo: 'cifras', cifras: [{ valor: '2', etiqueta: 'pedidos' }] },
    ])
  })

  it('el error del servidor llega con su texto y un JSON roto no rompe la lectura', () => {
    const l = crearLectorSse()
    expect(l.agregar('data:{mal\n\nevent:error\ndata:{"error":"Hot no puede responder ahora."}\n\n'))
      .toEqual([{ tipo: 'error', texto: 'Hot no puede responder ahora.' }])
  })

  it('cerrar lee el último evento aunque falte la línea en blanco', () => {
    const l = crearLectorSse()
    l.agregar('event:done\ndata:{}')
    expect(l.cerrar()).toEqual([{ tipo: 'fin' }])
  })
})
