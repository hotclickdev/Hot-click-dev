import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'

/**
 * C-10 / H-95: la política prometía «escribí desde Mis Pedidos» para pedir una devolución o reportar una garantía,
 * pero «Mis pedidos» no tiene esa opción. El canal real es el correo de soporte (WhatsApp solo para consultas).
 * Los plazos (8 días hábiles de retracto, 40 días de garantía) no cambian.
 */
const fuente = readFileSync(resolve(__dirname, 'devolucionesData.tsx'), 'utf8')

const MIS_PEDIDOS = /mis pedidos|my orders|meus pedidos|\/mis-pedidos/i

type Locale = { comprador: { legal: { waNota: string } }; informacion: Record<string, string> }
const IDIOMAS: [string, Locale][] = [['es', es as Locale], ['en', en as Locale], ['pt', pt as Locale]]

describe('política de devoluciones: canal para pedir la devolución', () => {
  it('no promete «Mis Pedidos» como canal y el paso 1 manda al correo de soporte', () => {
    expect(fuente).not.toMatch(MIS_PEDIDOS)
    const paso1 = fuente.slice(fuente.indexOf('Paso 1'), fuente.indexOf('Paso 2'))
    expect(paso1).toContain('IDENTIDAD_COMERCIANTE.correo')
    expect(paso1).toContain('WhatsApp sirve para consultas')
  })

  it('los plazos siguen iguales', () => {
    expect(fuente).toContain('8 días hábiles')
    expect(fuente).toContain('40 días')
    expect(fuente).toContain('merchantReturnDays: 8')
  })

  it.each(IDIOMAS)('%s: la nota de WhatsApp y la ayuda no mandan a reclamar desde Mis pedidos', (_id, loc) => {
    expect(loc.comprador.legal.waNota).not.toMatch(MIS_PEDIDOS)
    for (const clave of ['returnStep1Desc', 'faq6a', 'faq7a']) {
      const texto = loc.informacion[clave]
      expect(texto, clave).toBeTruthy()
      expect(texto, clave).not.toMatch(MIS_PEDIDOS)
      expect(texto, clave).toContain('40')
    }
  })
})
