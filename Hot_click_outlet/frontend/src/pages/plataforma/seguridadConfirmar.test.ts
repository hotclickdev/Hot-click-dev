import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

/**
 * QA de la pantalla Acceso (plataforma/seguridad). Como en adminPantallas.test.ts, se lee el fuente:
 * ningún bloqueo ocurre sin confirmar y un fallo de carga nunca dice que no hay nada.
 */
const src = readFileSync(new URL('./SeguridadPlataforma.tsx', import.meta.url), 'utf8')

describe('Acceso: ningún bloqueo ocurre sin confirmar', () => {
  it('bloquear, quitar y alternar cuenta pasan por HojaConfirmacion, no al primer toque', () => {
    expect(src).toContain('<HojaConfirmacion')
    expect(src).not.toContain('globalThis.confirm(')
    const abrir = src.slice(src.indexOf('async function bloquear()'), src.indexOf('async function confirmarHoja()'))
    expect(abrir).toContain("setHoja({ tipo: 'bloquear' })")
    expect(abrir).not.toContain('securityService.')
    const quitar = src.slice(src.indexOf('function desbloquear('), src.indexOf('async function confirmarHoja()'))
    expect(quitar).toContain("setHoja({ tipo: 'quitar', ip: valor })")
    expect(quitar).not.toContain('securityService.')
    const confirmar = src.slice(src.indexOf('async function confirmarHoja()'), src.indexOf('async function resolverAlerta('))
    expect(confirmar).toContain('securityService.bloquearIp(')
    expect(confirmar).toContain('securityService.desbloquearIp(')
    expect(src).not.toContain('void alternarCuenta(')
  })

  it('la hoja nombra la IP o la cuenta afectada', () => {
    expect(src).toContain('¿Bloquear ${ip.trim()}?')
    expect(src).toContain('¿Quitar el bloqueo de ${hoja.ip}?')
    expect(src).toContain("${hoja.bloqueada ? 'Desbloquear' : 'Bloquear'} ${hoja.nombre}?")
  })

  it('mientras se envía el botón queda apagado (un toque doble no manda dos veces)', () => {
    expect(src).toContain('disabled={ocupado}')
    expect(src).toContain("disabled={idResolviendo !== ''}")
    expect(src).toContain('ocupado={ocupado}')
  })
})

describe('Acceso: los campos y errores se leen bien', () => {
  it('IP y Motivo tienen etiqueta visible, no solo el texto de ejemplo', () => {
    expect(src).toContain('htmlFor="ip-bloqueo"')
    expect(src).toContain('id="ip-bloqueo"')
    expect(src).toContain('htmlFor="motivo-bloqueo"')
    expect(src).toContain('id="motivo-bloqueo"')
  })

  it('16 px en celular y el error se anuncia con role="alert"', () => {
    expect(src).toContain('text-base sm:text-sm')
    expect(src).toContain('role="alert"')
  })
})

describe('Acceso: un fallo de carga nunca dice que no hay nada', () => {
  it('sesiones e IPs sospechosas muestran que no se pudo cargar, con Reintentar', () => {
    expect(src).toContain('No se pudieron cargar las sesiones activas.')
    expect(src).toContain('No se pudieron cargar las IPs sospechosas.')
    expect((src.match(/Reintentar/g) ?? []).length).toBeGreaterThanOrEqual(3)
  })

  it('las cifras muestran «—» y «Nada pendiente» desaparece si la carga falló', () => {
    expect(src).toContain("fallos.includes('alertas') ? '—'")
    expect(src).toContain("fallos.includes('bloqueos') ? '—'")
    expect(src).toContain("!fallos.includes('alertas') &&")
  })

  it('el error de Cuentas se limpia cuando la recarga sale bien', () => {
    expect(src).toContain("setFilas(filasDe(r.data)); setError('')")
  })

  it('el error al resolver sale en la tarjeta donde se tocó, no en «Bloquear IP»', () => {
    expect(src).toContain('falloResolviendo?.id === id')
  })
})

describe('Acceso: lo que no debía cambiar sigue igual', () => {
  it('los eventos siguen pasando por eventoAcceso(tipo)', () => {
    expect(src).toContain('eventoAcceso(tipo)')
  })
})
