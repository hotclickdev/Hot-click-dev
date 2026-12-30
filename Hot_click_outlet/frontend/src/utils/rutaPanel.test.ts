import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { chatModalVisible } from '@/components/ai/aiChat/chatSurface'
import { esRutaVisitante } from '@/components/ui/flotantes/flotantesHelpers'
import { esRutaPanel } from './rutaPanel'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

describe('esRutaPanel', () => {
  it('reconoce los paneles', () => {
    expect(esRutaPanel('/admin')).toBe(true)
    expect(esRutaPanel('/admin/pedidos')).toBe(true)
    expect(esRutaPanel('/pos/pago/abc')).toBe(true)
    expect(esRutaPanel('/plataforma/negocios')).toBe(true)
    expect(esRutaPanel('/emprendedor/pedidos')).toBe(true)
    expect(esRutaPanel('/pyme')).toBe(true)
    expect(esRutaPanel('/negocio-plus/reportes')).toBe(true)
  })

  it('la caja (/caja) es un panel, no una pantalla del comprador (P2-6)', () => {
    expect(esRutaPanel('/caja')).toBe(true)
    expect(esRutaPanel('/caja/historial')).toBe(true)
    expect(esRutaPanel('/caja/caja')).toBe(true)
  })

  it('deja al comprador fuera de los paneles', () => {
    expect(esRutaPanel('/')).toBe(false)
    expect(esRutaPanel('/productos/12')).toBe(false)
    expect(esRutaPanel('/tienda/casa-luna')).toBe(false)
    expect(esRutaPanel('/administracion-falsa')).toBe(false)
    expect(esRutaPanel('/cajas')).toBe(false)
    expect(esRutaPanel('/checkout')).toBe(false)
  })
})

describe('la caja no recibe nada del comprador', () => {
  it('sin asistente del marketplace (chatModalVisible)', () => {
    expect(chatModalVisible('/caja', false, false)).toBe(false)
    expect(chatModalVisible('/caja/historial', false, false)).toBe(false)
    expect(chatModalVisible('/productos/14', false, false)).toBe(true)
  })

  it('sin la variante Figma del visitante en cargas y avisos (esRutaVisitante)', () => {
    expect(esRutaVisitante('/caja')).toBe(false)
    expect(esRutaVisitante('/caja/historial')).toBe(false)
    expect(esRutaVisitante('/productos/12')).toBe(true)
  })

  it('/plataforma conserva la variante que ya tenía (no es parte de este cambio)', () => {
    expect(esRutaVisitante('/plataforma/negocios')).toBe(true)
  })

  it('error, franja «Sin conexión», analítica y asistente usan la misma función', () => {
    for (const archivo of [
      '../app/ErrorBoundaryPorArea.tsx',
      '../components/comprador/estados/AvisoSinConexion.tsx',
      '../app/AppChrome.tsx',
      '../components/ai/aiChat/chatSurface.ts',
      '../components/ui/flotantes/flotantesHelpers.ts',
    ]) {
      expect(leer(archivo), archivo).toContain("from '@/utils/rutaPanel'")
    }
  })
})
