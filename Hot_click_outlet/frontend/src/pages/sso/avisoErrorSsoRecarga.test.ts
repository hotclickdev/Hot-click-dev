import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

// S-051: el aviso de error del ingreso con Google se guarda en sessionStorage y el login lo lee UNA vez al montar.
// Si SSOComplete navegaba a /login justo después de pedir a Clerk que recargue en /login, el login montaba, borraba el
// aviso y la recarga lo dejaba vacío. La salida debe cortar si Clerk ya va a recargar.
describe('SSOComplete: el aviso de error sobrevive a la recarga de Clerk', () => {
  const fuente = readFileSync(join(__dirname, '..', 'SSOComplete.tsx'), 'utf8')

  it('no navega a /login cuando signOut ya redirige (recargara)', () => {
    expect(fuente).toMatch(/recargara = true/)
    expect(fuente).toMatch(/if \(recargara\) return/)
  })

  it('guarda el aviso antes de cerrar la sesión de Clerk', () => {
    const iGuardar = fuente.indexOf('guardarAvisoErrorSso(msg)')
    const iSalir = fuente.indexOf("signOut({ redirectUrl: '/login' })")
    expect(iGuardar).toBeGreaterThan(-1)
    expect(iSalir).toBeGreaterThan(iGuardar)
  })
})
