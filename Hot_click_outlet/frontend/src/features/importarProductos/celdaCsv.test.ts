import { describe, expect, it } from 'vitest'
import { celdaCsv } from './descargas'

describe('celdaCsv neutraliza fórmulas', () => {
  it.each([
    ['=1+1', "'=1+1"],
    ['+cmd', "'+cmd"],
    ['-cmd', "'-cmd"],
    ['@SUM(A1)', "'@SUM(A1)"],
    ['\tx', "'\tx"],
    ['​=1+1', "'​=1+1"],
    ['‌+1x', "'‌+1x"],
    ['‍@a', "'‍@a"],
    ['＝1+1', "'＝1+1"],
    [' =1', "' =1"],
  ])('%j', (entrada, esperado) => {
    expect(celdaCsv(entrada)).toBe(esperado)
  })

  it('CR inicial se neutraliza y se entrecomilla', () => {
    expect(celdaCsv('\r=1')).toBe('"\'\r=1"')
  })

  it('valor normal queda igual', () => {
    expect(celdaCsv('Camisa azul')).toBe('Camisa azul')
    expect(celdaCsv(12.5)).toBe('12.5')
  })

  it('comillas y separadores se escapan', () => {
    expect(celdaCsv('dice "hola"')).toBe('"dice ""hola"""')
    expect(celdaCsv('a;b')).toBe('"a;b"')
    expect(celdaCsv('=A;"b"')).toBe('"\'=A;""b"""')
  })

  it('coma y saltos de línea se entrecomillan', () => {
    expect(celdaCsv('x,=cmd')).toBe('"x,=cmd"')
    expect(celdaCsv('x\n=cmd')).toBe('"x\n=cmd"')
    expect(celdaCsv('x\r\n=cmd')).toBe('"x\r\n=cmd"')
    expect(celdaCsv('\u2060\uFF0Bcmd,1')).toBe('"\'\u2060\uFF0Bcmd,1"')
  })
})
