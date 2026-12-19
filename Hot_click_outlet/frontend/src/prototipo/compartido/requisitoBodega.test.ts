import { describe, expect, it } from 'vitest'
import { estadoRequisitoBodega } from './requisitoBodega'

describe('estadoRequisitoBodega', () => {
  it('sin bodegas avisa; con alguna deja pasar', () => {
    expect(estadoRequisitoBodega(0)).toBe('falta')
    expect(estadoRequisitoBodega(1)).toBe('ok')
    expect(estadoRequisitoBodega(4)).toBe('ok')
  })

  it('mientras carga o si falla la consulta no bloquea', () => {
    expect(estadoRequisitoBodega(null)).toBe('cargando')
  })
})
