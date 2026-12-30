import { describe, expect, it } from 'vitest'
import { MAX_FOTOS, mezclarFotos, reemplazarFoto } from './multiImagePickerFotos'

describe('multiImagePickerFotos', () => {
  it('mezclarFotos agrega las nuevas a la lista más reciente, no a la de al empezar', () => {
    const alEmpezar = ['a', 'b', 'c']
    const masReciente = ['a', 'c']
    expect(mezclarFotos(masReciente, ['d']).fotos).toEqual(['a', 'c', 'd'])
    expect(mezclarFotos(masReciente, []).fotos).toEqual(['a', 'c'])
    expect(alEmpezar).toEqual(['a', 'b', 'c'])
  })

  it('mezclarFotos recorta al tope y cuenta las omitidas', () => {
    const llenas = Array.from({ length: MAX_FOTOS }, (_, i) => `u${i}`)
    const sinEspacio = mezclarFotos(llenas, ['x', 'y'])
    expect(sinEspacio.fotos).toEqual(llenas)
    expect(sinEspacio.omitidas).toBe(2)
    const conEspacio = mezclarFotos(['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'], ['i', 'j', 'k'])
    expect(conEspacio.fotos).toEqual(['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j'])
    expect(conEspacio.omitidas).toBe(1)
  })

  it('mezclarFotos no muta la lista que recibe', () => {
    const actuales = ['a', 'b']
    mezclarFotos(actuales, ['c'])
    expect(actuales).toEqual(['a', 'b'])
  })

  it('reemplazarFoto cambia la foto original en la lista más reciente', () => {
    const recientes = ['a', 'b', 'c']
    expect(reemplazarFoto(recientes, 'b', 'z')).toEqual(['a', 'z', 'c'])
    expect(recientes).toEqual(['a', 'b', 'c'])
  })

  it('reemplazarFoto no re-agrega una foto que ya se quitó', () => {
    expect(reemplazarFoto(['a', 'c'], 'b', 'z')).toBeNull()
    expect(reemplazarFoto([], 'a', 'z')).toBeNull()
  })

  it('reemplazarFoto cambia solo la primera coincidencia', () => {
    expect(reemplazarFoto(['a', 'a'], 'a', 'z')).toEqual(['z', 'a'])
  })
})
