import { describe, expect, it, vi } from 'vitest'
import type { useSignIn, useSignUp } from '@clerk/react/legacy'
import { iniciarGoogleSiListo, type ClienteOAuthClerk, type EstadoClerkSocial } from './googleOAuth'

function clienteFalso() {
  return { authenticateWithRedirect: vi.fn<ClienteOAuthClerk['authenticateWithRedirect']>().mockResolvedValue(undefined) }
}

describe('iniciarGoogleSiListo (clic en «Continuar con Google»)', () => {
  it('con isLoaded=true llama a authenticateWithRedirect con oauth_google y las rutas SSO', async () => {
    const cliente = clienteFalso()
    const alIniciar = vi.fn()
    await expect(iniciarGoogleSiListo({ isLoaded: true, cliente }, 'https://hotclick.lat', alIniciar)).resolves.toBe('redirigiendo')
    expect(alIniciar).toHaveBeenCalledTimes(1)
    expect(cliente.authenticateWithRedirect).toHaveBeenCalledTimes(1)
    expect(cliente.authenticateWithRedirect).toHaveBeenCalledWith({
      strategy: 'oauth_google',
      redirectUrl: 'https://hotclick.lat/sso-callback',
      redirectUrlComplete: 'https://hotclick.lat/sso-complete',
    })
  })

  it('con isLoaded=false no llama a Clerk ni muestra el spinner', async () => {
    const cliente = clienteFalso()
    const alIniciar = vi.fn()
    await expect(iniciarGoogleSiListo({ isLoaded: false, cliente }, 'https://hotclick.lat', alIniciar)).resolves.toBe('no-cargado')
    expect(cliente.authenticateWithRedirect).not.toHaveBeenCalled()
    expect(alIniciar).not.toHaveBeenCalled()
  })

  it('cargado pero sin cliente devuelve «sin-cliente» y no redirige', async () => {
    const alIniciar = vi.fn()
    await expect(iniciarGoogleSiListo({ isLoaded: true, cliente: null }, 'https://hotclick.lat', alIniciar)).resolves.toBe('sin-cliente')
    expect(alIniciar).not.toHaveBeenCalled()
  })

  it('propaga el error de Clerk para que el botón lo muestre', async () => {
    const cliente = { authenticateWithRedirect: vi.fn<ClienteOAuthClerk['authenticateWithRedirect']>().mockRejectedValue(new Error('oauth')) }
    await expect(iniciarGoogleSiListo({ isLoaded: true, cliente }, 'https://hotclick.lat')).rejects.toThrow('oauth')
  })
})

// Guardia de tipos (la corre `pnpm typecheck`): lo que devuelven los hooks de @clerk/react/legacy encaja en
// EstadoClerkSocial sin casts. Si una versión de Clerk quita isLoaded o authenticateWithRedirect, esto no compila.
export const estadoDesdeSignIn = (r: ReturnType<typeof useSignIn>): EstadoClerkSocial => ({ isLoaded: r.isLoaded, cliente: r.signIn })
export const estadoDesdeSignUp = (r: ReturnType<typeof useSignUp>): EstadoClerkSocial => ({ isLoaded: r.isLoaded, cliente: r.signUp })
