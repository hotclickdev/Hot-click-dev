import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync, readdirSync, statSync, existsSync } from 'node:fs'
import path from 'node:path'
import { MemoryRouter } from 'react-router-dom'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import { diferenciaCuadrePos, efectivoEsperadoPos } from './cierreTurnoPos'
import { baseCajaDesdePath } from './baseCaja'
import CierreTurnoModal from './CierreTurnoModal'
import POSHeader from './POSHeader'

vi.mock('@/store/authStore', () => {
  const estado = { empresaNombre: 'Demo', userName: 'Ana', userRole: 'EMPRENDEDOR' }
  const hook = (sel: (s: typeof estado) => unknown) => sel(estado)
  hook.getState = () => estado
  return { default: hook }
})

describe('cuadre del cierre de turno', () => {
  const turno = { montoInicial: 10000, totalEfectivo: 5000 }

  it('el efectivo esperado es el fondo inicial más lo cobrado en efectivo', () => {
    expect(efectivoEsperadoPos(turno)).toBe(15000)
    expect(efectivoEsperadoPos({})).toBe(0)
  })

  it('la diferencia es contado menos esperado: sobrante, faltante o exacto', () => {
    expect(diferenciaCuadrePos(turno, 16000)).toBe(1000)
    expect(diferenciaCuadrePos(turno, 14000)).toBe(-1000)
    expect(diferenciaCuadrePos(turno, 15000)).toBe(0)
  })

  it('sin contar nada no hay diferencia que mostrar (₡0 se cierra con la casilla «sin efectivo»)', () => {
    expect(diferenciaCuadrePos(turno, 0)).toBeNull()
  })
})

describe('cierre de turno dentro del POS', () => {
  it('el modal muestra el resumen del turno y el efectivo esperado', async () => {
    await i18n.changeLanguage('es')
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ToastProvider, null, createElement(CierreTurnoModal, {
      open: true,
      onClose: () => undefined,
      onCerrado: () => undefined,
      turno: { id: 7, montoInicial: 10000, totalEfectivo: 5000, totalSinpe: 3000, totalTarjeta: 2000, numTransacciones: 4 },
    }))))
    expect(html).toContain('role="dialog"')
    expect(html).toContain('Efectivo esperado')
    expect(html).toContain('15.000')
    expect(html).toContain('Notas del turno')
    // Con ₡0 contado hay que marcar «sin efectivo» antes de cerrar.
    expect(html).toContain('Contá el efectivo primero')
    expect(html).toContain('disabled')
  })

  it('cerrado, el modal no pinta nada', () => {
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ToastProvider, null, createElement(CierreTurnoModal, {
      open: false, onClose: () => undefined, onCerrado: () => undefined, turno: { id: 7 },
    }))))
    expect(html).not.toContain('role="dialog"')
  })

  it('la cabecera ofrece «Cerrar turno» solo con turno abierto y ya no enlaza al cuadre', async () => {
    await i18n.changeLanguage('es')
    const con = renderToStaticMarkup(createElement(MemoryRouter, { initialEntries: ['/pyme/pos'] },
      createElement(ToastProvider, null, createElement(POSHeader, { turno: { id: 1 }, step: 'venta', onCerrarTurno: () => undefined }))))
    expect(con).toContain('Cerrar turno')
    expect(con).not.toContain('/caja"')
    expect(con).not.toContain('Cuadre')
    const sin = renderToStaticMarkup(createElement(MemoryRouter, { initialEntries: ['/pyme/pos'] },
      createElement(ToastProvider, null, createElement(POSHeader, { turno: null, step: 'venta', onCerrarTurno: () => undefined }))))
    expect(sin).not.toContain('Cerrar turno')
  })

  it('las rutas de cada plan siguen resolviendo la base del POS (a donde redirige /pos/caja)', () => {
    expect(baseCajaDesdePath('/pyme/pos/caja')).toBe('/pyme/pos')
    expect(baseCajaDesdePath('/emprendedor/pos/caja')).toBe('/emprendedor/pos')
    expect(baseCajaDesdePath('/negocio-plus/pos/caja')).toBe('/negocio-plus/pos')
    expect(baseCajaDesdePath('/caja/caja')).toBe('/caja')
  })

  it('la ruta pos/caja redirige al POS y la pantalla vieja ya no existe', () => {
    const shell = readFileSync(path.resolve(__dirname, '../../../app/CajaShell.tsx'), 'utf8')
    expect(shell).toMatch(/path="caja" element=\{<IrAlPos \/>\}/)
    expect(shell).not.toContain('AdminPOSCaja')
    expect(existsSync(path.resolve(__dirname, 'AdminPOSCaja.tsx'))).toBe(false)
  })

  it('ningún enlace de la app apunta ya a la pantalla de cuadre', () => {
    const raiz = path.resolve(__dirname, '../../..')
    const hallazgos: string[] = []
    const recorrer = (dir: string) => {
      for (const nombre of readdirSync(dir)) {
        const ruta = path.join(dir, nombre)
        if (statSync(ruta).isDirectory()) { recorrer(ruta); continue }
        if (!/\.(ts|tsx)$/.test(nombre) || /\.test\./.test(nombre)) continue
        const txt = readFileSync(ruta, 'utf8')
        // `/pos/caja/...` del servicio son llamadas a la API, no enlaces de pantalla.
        if (/\/caja\/caja|\$\{baseCaja\}\/caja|to="[^"]*pos\/caja"/.test(txt)) hallazgos.push(path.relative(raiz, ruta))
      }
    }
    recorrer(raiz)
    expect(hallazgos).toEqual([])
  })
})
