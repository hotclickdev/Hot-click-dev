import { describe, expect, it } from 'vitest'
import { enlacePermitido, partirEnlaces } from './enlacesChat'

describe('enlaces tocables del chat de IA', () => {
  it('convierte el enlace de pago de hotclick.lat y deja la puntuación afuera', () => {
    const t = partirEnlaces('Para pagar, entrá directo: https://hotclick.lat/checkout. Listo.')
    expect(t).toEqual([
      { tipo: 'texto', texto: 'Para pagar, entrá directo: ' },
      { tipo: 'enlace', texto: 'https://hotclick.lat/checkout', href: 'https://hotclick.lat/checkout', externo: false },
      { tipo: 'texto', texto: '. Listo.' },
    ])
  })

  it('wa.me con solo dígitos abre afuera', () => {
    expect(enlacePermitido('https://wa.me/50600001111')).toEqual({ href: 'https://wa.me/50600001111', externo: true })
  })

  it.each([
    'https://wa.me/50600001111?text=hola',
    'https://hotclick.lat.evil.com/checkout',
    'https://evilhotclick.lat/x',
    'https://user@hotclick.lat/x',
    'http://hotclick.lat/checkout',
    'https://hotclick.lat:8443/x',
    'https://example.com',
  ])('no hace tocable %s', url => {
    expect(enlacePermitido(url)).toBeNull()
    expect(partirEnlaces(`ver ${url}`).every(t => t.tipo === 'texto')).toBe(true)
  })

  it('texto sin enlaces queda igual', () => {
    expect(partirEnlaces('Hola, ¿qué buscás?')).toEqual([{ tipo: 'texto', texto: 'Hola, ¿qué buscás?' }])
  })
})
