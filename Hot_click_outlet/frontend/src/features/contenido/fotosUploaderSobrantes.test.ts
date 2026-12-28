import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { repartirFotos } from './repartoFotos'

const foto = (nombre: string) => new File(['foto'], nombre, { type: 'image/jpeg' })
const MAX = 6

describe('repartirFotos', () => {
  it('con espacio para 1 de 2 fotos, sube la primera y la otra queda afuera', () => {
    const r = repartirFotos(MAX, [foto('a.jpg'), foto('b.jpg')], MAX - 1)
    expect(r.suben.map((f) => f.name)).toEqual(['a.jpg'])
    expect(r.sobran.map((f) => f.name)).toEqual(['b.jpg'])
  })

  it('si entran todas, nada queda afuera', () => {
    const r = repartirFotos(MAX, [foto('a.jpg'), foto('b.jpg')], 0)
    expect(r.suben).toHaveLength(2)
    expect(r.sobran).toHaveLength(0)
  })

  it('si sobran más de 3, solo se avisan las 3 primeras', () => {
    const r = repartirFotos(MAX, [foto('1.jpg'), foto('2.jpg'), foto('3.jpg'), foto('4.jpg'), foto('5.jpg')], MAX - 1)
    expect(r.suben).toHaveLength(1)
    expect(r.sobran.map((f) => f.name)).toEqual(['2.jpg', '3.jpg', '4.jpg'])
  })

  it('sin espacio, ninguna sube y se avisan hasta 3', () => {
    const r = repartirFotos(MAX, [foto('a.jpg'), foto('b.jpg'), foto('c.jpg'), foto('d.jpg')], MAX)
    expect(r.suben).toHaveLength(0)
    expect(r.sobran).toHaveLength(3)
  })

  it('las claves del aviso y del avance existen en los tres idiomas', () => {
    // fallbackLng: false: si faltara la clave en en/pt, caería a es y el test no lo vería.
    for (const lng of ['es', 'en', 'pt']) {
      for (const clave of ['contenido.medios.limiteFotos', 'contenido.medios.subiendoFoto', 'contenido.medios.fotosContador']) {
        expect(i18n.exists(clave, { lng, fallbackLng: false }), `${clave} en ${lng}`).toBe(true)
      }
      expect(i18n.t('contenido.medios.limiteFotos', { lng, max: MAX })).not.toContain('limiteFotos')
      expect(i18n.t('contenido.medios.subiendoFoto', { lng })).not.toContain('subiendoFoto')
      expect(i18n.t('contenido.medios.fotosContador', { lng, cantidad: 1, max: MAX })).not.toContain('fotosContador')
    }
  })
})
