import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const fuente = readFileSync(fileURLToPath(new URL('./SocialLoginButtons.tsx', import.meta.url)), 'utf8')

describe('SocialLoginButtons — hooks de Clerk', () => {
  it('usa la API clásica (@clerk/react/legacy), que trae isLoaded y authenticateWithRedirect', () => {
    expect(fuente).toMatch(/import \{ useSignIn, useSignUp \} from '@clerk\/react\/legacy'/)
  })

  it('no toma useSignIn/useSignUp de la raíz de @clerk/react (API de señales en v6)', () => {
    expect(fuente).not.toMatch(/import \{[^}]*useSign(In|Up)[^}]*\} from '@clerk\/react'/)
  })

  it('no castea los hooks con «as unknown as» (el doble cast escondió el fallo de v6)', () => {
    expect(fuente).not.toMatch(/useSign(In|Up)\(\)\s+as\s/)
    expect(fuente).not.toContain('as unknown as')
  })
})
