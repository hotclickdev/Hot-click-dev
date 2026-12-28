import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, vi } from 'vitest'
import { escapeCierraCamara } from '@/components/inventario/BarcodeCameraScan'
import { escapeCierraVentana } from './PosRetiroTelegramModal'

// Solo se prueba la lógica de capas: la cámara y la API no corren en la prueba.
vi.mock('@/services/api', () => ({ default: { post: vi.fn() } }))

describe('capas de Escape en la ventana de retiro de Telegram', () => {
  it('una tecla cierra una sola capa: con la cámara abierta, la ventana espera', () => {
    expect(escapeCierraCamara('Escape')).toBe(true)
    expect(escapeCierraVentana(true, true, false)).toBe(false)
  })

  it('con la cámara cerrada, Escape cierra la ventana', () => {
    expect(escapeCierraCamara('Escape')).toBe(true)
    expect(escapeCierraVentana(true, false, false)).toBe(true)
  })

  it('mientras se envía el canje, Escape no cierra nada', () => {
    expect(escapeCierraVentana(true, false, true)).toBe(false)
    expect(escapeCierraVentana(true, true, true)).toBe(false)
  })

  it('ventana cerrada: Escape no hace nada', () => {
    expect(escapeCierraVentana(false, false, false)).toBe(false)
  })

  it('teclas que no son Escape no tocan la cámara', () => {
    expect(escapeCierraCamara('Enter')).toBe(false)
    expect(escapeCierraCamara('Tab')).toBe(false)
  })
})

describe('la ventana y la cámara se anuncian y se usan por teclado', () => {
  const codigo = (archivo: string) => readFileSync(resolve(__dirname, archivo), 'utf8')

  it('la ventana usa el truco de foco, anuncia el resultado y tiene botones de 44 px', () => {
    const fuente = codigo('./PosRetiroTelegramModal.tsx')
    expect(fuente).toContain('useFocusTrap')
    expect(fuente).toContain('role="status"')
    expect(fuente).toContain('aria-modal="true"')
    expect(fuente.match(/min-h-11/g)).toHaveLength(3)
    expect(fuente).toContain('text-base sm:text-sm')
  })

  it('la cámara es un diálogo con nombre, el foco entra a Cerrar y su error se anuncia', () => {
    const fuente = codigo('../../../components/inventario/BarcodeCameraScan.tsx')
    expect(fuente).toContain('useFocusTrap')
    expect(fuente).toContain('role="dialog"')
    expect(fuente).toContain('aria-modal="true"')
    expect(fuente).toContain("t('admin.escaner.titulo')")
    expect(fuente).toContain('min-h-11 min-w-11')
    expect(fuente).toContain('role="alert"')
  })
})
