import { describe, expect, it } from 'vitest'
import { revisarCambioContrasena } from './cambiarContrasena'
import es from '@/i18n/locales/es.json'

type Dic = Record<string, Record<string, string>>
const tDe = (d: Dic) => (k: string, o?: Record<string, string>) => {
  const [ns, clave] = k.split('.')
  return (d[ns]?.[clave] ?? '').replace('{{lista}}', o?.lista ?? '')
}
const t = tDe(es as unknown as Dic)

describe('revisarCambioContrasena (ventana de cambiar contraseña)', () => {
  it('«abcdefgh» muestra que falta una mayúscula y un número, sin llamar al servidor', () => {
    expect(revisarCambioContrasena('abcdefgh', 'abcdefgh', t)).toBe('Te falta una mayúscula y un número')
  })

  it('revisa primero lo que falta y después si las dos coinciden', () => {
    expect(revisarCambioContrasena('abcdefgh1', 'abcdefgh1', t)).toBe('Te falta una mayúscula')
    expect(revisarCambioContrasena('Abcdefg1', 'Abcdefg2', t)).toBe('Las contraseñas no coinciden')
  })

  it('cumple la política y coincide: null (la igualdad con la actual la decide el servidor)', () => {
    expect(revisarCambioContrasena('Abcdefg1', 'Abcdefg1', t)).toBeNull()
  })
})
