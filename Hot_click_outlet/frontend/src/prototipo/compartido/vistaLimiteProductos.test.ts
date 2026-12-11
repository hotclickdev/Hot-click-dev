import { describe, expect, it } from 'vitest'
import { vistaContadorProductos } from './vistaLimiteProductos'

describe('vistaContadorProductos (P1-7)', () => {
  it('muestra «3 de 5 productos» sin aviso cuando falta bastante', () => {
    const v = vistaContadorProductos(3, 5)
    expect(v.texto).toBe('3 de 5 productos')
    expect(v.estado).toBe('ok')
    expect(v.porcentaje).toBe(60)
    expect(v.aviso).toBeNull()
  })

  it('avisa cuando queda poco (80 % o más)', () => {
    const v = vistaContadorProductos(4, 5)
    expect(v.estado).toBe('cerca')
    expect(v.aviso).toBe('Te queda 1 producto disponible en tu plan.')
    expect(vistaContadorProductos(12, 15).aviso).toBe('Te quedan 3 productos disponibles en tu plan.')
  })

  it('en el tope dice que llegó al límite y manda a mejorar el plan', () => {
    const v = vistaContadorProductos(5, 5)
    expect(v.estado).toBe('limite')
    expect(v.porcentaje).toBe(100)
    expect(v.aviso).toContain('Llegaste al límite')
  })

  it('con más productos que el tope (negocio anterior al recorte) los conserva y lo dice', () => {
    const v = vistaContadorProductos(7, 5)
    expect(v.texto).toBe('7 de 5 productos')
    expect(v.estado).toBe('sobre')
    expect(v.porcentaje).toBe(100)
    expect(v.aviso).toContain('Los conservás todos')
  })

  it('con tope -1 (Negocio Plus) no hay barra ni aviso', () => {
    const v = vistaContadorProductos(120, -1)
    expect(v.texto).toBe('120 productos · sin límite en tu plan')
    expect(v.estado).toBe('sinLimite')
    expect(v.porcentaje).toBeNull()
    expect(v.aviso).toBeNull()
    expect(vistaContadorProductos(1, -1).texto).toBe('1 producto · sin límite en tu plan')
  })

  it('un conteo negativo o con decimales no rompe el texto', () => {
    expect(vistaContadorProductos(-2, 5).texto).toBe('0 de 5 productos')
    expect(vistaContadorProductos(2.9, 5).texto).toBe('2 de 5 productos')
  })
})
