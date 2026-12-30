import { describe, expect, it, vi } from 'vitest'

const { post } = vi.hoisted(() => ({ post: vi.fn().mockResolvedValue({ data: {} }) }))
vi.mock('@/services/api', () => ({ default: { post } }))

import { authService } from '@/services/authService'
import { leer } from './helpers'

describe('2FA: setup y activate llevan la contraseña actual', () => {
  it('setup2FA manda { contrasena }', async () => {
    await authService.setup2FA('Clave1234!')
    expect(post).toHaveBeenCalledWith('/auth/2fa/setup', { contrasena: 'Clave1234!' })
  })
  it('setup2FA con la app activa manda también el código vigente', async () => {
    await authService.setup2FA('Clave1234!', '654321')
    expect(post).toHaveBeenCalledWith('/auth/2fa/setup', { contrasena: 'Clave1234!', code: '654321' })
  })
  it('activate2FA manda { code, contrasena }', async () => {
    await authService.activate2FA('123456', 'Clave1234!')
    expect(post).toHaveBeenCalledWith('/auth/2fa/activate', { code: '123456', contrasena: 'Clave1234!' })
  })
  it('activate2FA agrega el código del correo solo cuando el servidor lo pidió', async () => {
    await authService.activate2FA('123456', 'Clave1234!', '222222')
    expect(post).toHaveBeenLastCalledWith('/auth/2fa/activate', { code: '123456', contrasena: 'Clave1234!', codigoCorreo: '222222' })
    await authService.activate2FA('123456', 'Clave1234!', undefined)
    expect(post).toHaveBeenLastCalledWith('/auth/2fa/activate', { code: '123456', contrasena: 'Clave1234!' })
  })
  it('los dos modales bloquean el cierre con los códigos de recuperación en pantalla', () => {
    for (const modal of ['pages/perfil/TwoFAModal.tsx', 'pages/perfil/ElevarAdminModal.tsx']) {
      const codigo = leer(modal)
      expect(codigo).toContain('onClose={cerrar}')
      expect(codigo).toMatch(/if \(cierreBloqueado\((step|paso)\)\) \{ setError\(t\('profile\.twoFACodesKeep'\)\); return \}/)
      expect(codigo).toContain('onClick={confirmarCodigos}')
    }
  })
  it('la pantalla de 2FA del perfil pide la contraseña antes de configurar', () => {
    expect(leer('pages/perfil/TwoFAModal.tsx')).toContain('setup2FA(contrasena)')
  })
})
