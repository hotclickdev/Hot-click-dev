import { afterEach, describe, expect, it } from 'vitest'
import useAuthStore from '@/store/authStore'
import { RUTA_REGISTRAR_NEGOCIO } from '@/utils/destinoVender'
import { muestraAbrirNegocio, rutaAbrirNegocio } from './abrirNegocio'

const inicial = useAuthStore.getState()

/** Lee la cuenta igual que ProfilePage: del authStore real. */
function cuentaDelStore() {
  const s = useAuthStore.getState()
  return { userRole: s.userRole, empresaId: s.empresaId, rolEquipo: s.rolEquipo }
}

describe('tarjeta «¿Tenés un negocio?» en Mi cuenta', () => {
  afterEach(() => useAuthStore.setState(inicial, true))

  it('comprador sin negocio (cuenta nueva de Google) → se muestra y lleva a /registrar-negocio', () => {
    useAuthStore.setState({ userRole: 'USUARIO_FINAL', empresaId: null, rolEquipo: null })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(true)
    expect(rutaAbrirNegocio(cuentaDelStore())).toBe(RUTA_REGISTRAR_NEGOCIO)
  })

  it('emprendedor (ya tiene «Tu negocio») → no se muestra', () => {
    useAuthStore.setState({ userRole: 'EMPRENDEDOR', empresaId: 3, rolEquipo: null })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
  })

  it('ADMIN → no se muestra', () => {
    useAuthStore.setState({ userRole: 'ADMIN', empresaId: null, rolEquipo: null })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
  })

  it('equipo de un negocio → no se muestra', () => {
    useAuthStore.setState({ userRole: 'EMPRENDEDOR', empresaId: 3, rolEquipo: 'CAJERO' })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
    useAuthStore.setState({ userRole: 'USUARIO_FINAL', empresaId: 3, rolEquipo: null })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
    useAuthStore.setState({ userRole: 'USUARIO_FINAL', empresaId: null, rolEquipo: 'EDITOR' })
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
  })

  it('sin sesión → no se muestra', () => {
    expect(muestraAbrirNegocio(cuentaDelStore())).toBe(false)
  })
})
