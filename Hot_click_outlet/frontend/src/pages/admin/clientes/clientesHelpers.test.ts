import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { etiquetaCliente } from './clientesHelpers'

describe('etiquetaCliente', () => {
  it('une nombre, apellido y teléfono', () => {
    expect(etiquetaCliente({ nombre: 'Ana', apellidoPaterno: 'Mora', telefono: 'ext 12' })).toBe('Ana Mora ext 12')
  })

  it('omite lo que falta sin leer "undefined"', () => {
    expect(etiquetaCliente({ nombre: 'Ana' })).toBe('Ana')
    expect(etiquetaCliente({ apellidoPaterno: 'Mora', telefono: '' })).toBe('Mora')
  })
})

describe('tabla de clientes', () => {
  it('no cambia el rol de la fila y abre con un botón interno', () => {
    const codigo = readFileSync(fileURLToPath(new URL('../AdminClientes.tsx', import.meta.url)), 'utf8')

    expect(codigo).not.toContain('role="button"')
    expect(codigo).toContain('aria-label={etiquetaCliente(c)}')
  })
})
