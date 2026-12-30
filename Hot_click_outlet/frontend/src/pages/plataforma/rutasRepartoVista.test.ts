import { describe, expect, it } from 'vitest'
import { confirmacionRevocar, intentarCopiar, sePuedeCrear, sonVacios } from './rutasRepartoVista'

describe('rutasRepartoVista: vacíos según cada carga', () => {
  it('con ambas cargas bien y sin datos, muestra los dos vacíos', () => {
    expect(sonVacios({ pedidos: true, rutas: true }, false, false)).toEqual({ sinPedidos: true, sinRutas: true })
  })

  it('si fallaron pedidos no dice «No hay pedidos», aunque tampoco haya rutas cargadas', () => {
    expect(sonVacios({ pedidos: false, rutas: false }, false, false)).toEqual({ sinPedidos: false, sinRutas: false })
  })

  it('si fallaron las rutas no dice «Todavía no hay rutas»', () => {
    expect(sonVacios({ pedidos: true, rutas: false }, false, false)).toEqual({ sinPedidos: true, sinRutas: false })
    expect(sonVacios({ pedidos: false, rutas: true }, false, false)).toEqual({ sinPedidos: false, sinRutas: true })
  })

  it('con datos cargados no hay vacíos', () => {
    expect(sonVacios({ pedidos: true, rutas: true }, true, true)).toEqual({ sinPedidos: false, sinRutas: false })
  })

  it('recarga fallida con datos previos: conserva lo que se veía y no muestra vacíos', () => {
    const cargas = { pedidos: true, rutas: true }
    expect(sonVacios(cargas, true, true)).toEqual({ sinPedidos: false, sinRutas: false })
    expect(sePuedeCrear(cargas)).toBe(true)
  })
})

describe('rutasRepartoVista: crear ruta', () => {
  it('solo se puede crear cuando la carga de rutas terminó bien', () => {
    expect(sePuedeCrear({ pedidos: true, rutas: true })).toBe(true)
    expect(sePuedeCrear({ pedidos: true, rutas: false })).toBe(false)
    expect(sePuedeCrear({ pedidos: false, rutas: false })).toBe(false)
  })
})

describe('rutasRepartoVista: copiar el enlace', () => {
  it('copiado bien devuelve ok', async () => {
    const portapapeles = { writeText: () => Promise.resolve() } as unknown as Clipboard
    await expect(intentarCopiar('https://x', portapapeles)).resolves.toBe('ok')
  })

  it('copiado rechazado devuelve fallo', async () => {
    const portapapeles = { writeText: () => Promise.reject(new Error('no')) } as unknown as Clipboard
    await expect(intentarCopiar('https://x', portapapeles)).resolves.toBe('fallo')
  })

  it('sin portapapeles devuelve fallo', async () => {
    await expect(intentarCopiar('https://x')).resolves.toBe('fallo')
  })
})

describe('rutasRepartoVista: confirmación para revocar', () => {
  it('título y botón con la clave de revocar y el nombre en el texto', () => {
    const c = confirmacionRevocar('María', (k) => k)
    expect(c.titulo).toBe('rutasRepartoAdmin.revocar')
    expect(c.cta).toBe('rutasRepartoAdmin.revocar')
    expect(c.texto).toContain('María')
    expect(c.texto).toContain('repartidorRuta.invalido')
  })
})
