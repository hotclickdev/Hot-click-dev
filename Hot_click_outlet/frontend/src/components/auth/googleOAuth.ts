export type ClienteOAuthClerk = {
  authenticateWithRedirect: (opts: {
    strategy: 'oauth_google'
    redirectUrl: string
    redirectUrlComplete: string
  }) => Promise<unknown>
}

/** Redirige a Google vía Clerk; vuelve a /sso-callback → /sso-complete (clerk-sync). */
export function iniciarGoogle(cliente: ClienteOAuthClerk, origen: string): Promise<unknown> {
  return cliente.authenticateWithRedirect({
    strategy: 'oauth_google',
    redirectUrl: `${origen}/sso-callback`,
    redirectUrlComplete: `${origen}/sso-complete`,
  })
}

/** Lo que el botón necesita del hook de Clerk (`useSignIn`/`useSignUp` de `@clerk/react/legacy`). */
export type EstadoClerkSocial = {
  isLoaded: boolean
  cliente: ClienteOAuthClerk | null | undefined
}

/** `no-cargado`: Clerk todavía inicializa (no se hace nada); `sin-cliente`: Clerk cargó sin cliente; `redirigiendo`: se llamó a Google. */
export type ResultadoSocial = 'no-cargado' | 'sin-cliente' | 'redirigiendo'

/**
 * Lógica del clic en «Continuar con Google», sin React: con Clerk cargado llama a `authenticateWithRedirect`
 * (`oauth_google`); sin cargar no hace nada. `alIniciar` corre justo antes de redirigir (para mostrar el spinner).
 */
export async function iniciarGoogleSiListo(estado: EstadoClerkSocial, origen: string, alIniciar?: () => void): Promise<ResultadoSocial> {
  if (!estado.isLoaded) return 'no-cargado'
  if (!estado.cliente) return 'sin-cliente'
  alIniciar?.()
  await iniciarGoogle(estado.cliente, origen)
  return 'redirigiendo'
}
