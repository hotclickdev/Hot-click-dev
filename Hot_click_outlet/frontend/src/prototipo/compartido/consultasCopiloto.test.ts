import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

const leer = (f: string) => readFileSync(new URL(f, import.meta.url), 'utf8')

describe('Consultas con Hot sin cifras inventadas (H1)', () => {
  it('ningún archivo de la página contiene cifras ni productos de demo', () => {
    for (const f of ['./ConsultasPage.tsx', './ConsultasChat.tsx', './ConsultasMuyPronto.tsx', '../emprendedor/pages/ConsultasHotPage.tsx']) {
      expect(leer(f)).not.toMatch(/145\.000|320\.000|Auriculares|Tenés 4 productos/)
    }
  })
})
