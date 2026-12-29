import { describe, expect, it } from 'vitest'
import useAuthStore from './authStore'
import { esDuenoNegocio } from '@/utils/rolEquipo'

describe('Ver como el negocio: la vista es la del dueño', () => {
  it('entra como propietario y al salir recupera la sesión del admin', () => {
    useAuthStore.setState({ token: 'admin', userRole: 'ADMIN', rolEquipo: null, capacidades: null })
    useAuthStore.getState().impersonar({ accessToken: 'soporte', rol: 'EMPRENDEDOR', empresaId: 1 } as never)
    expect(useAuthStore.getState().rolEquipo).toBe('PROPIETARIO')
    expect(esDuenoNegocio(useAuthStore.getState().rolEquipo)).toBe(true)
    useAuthStore.getState().salirImpersonacion()
    expect(useAuthStore.getState().rolEquipo).toBeNull()
  })
})
