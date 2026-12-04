import { describe, expect, it } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import BeneficioMesesGratis from './BeneficioMesesGratis'

async function html(lang: string, ui: React.ReactElement) {
  await i18n.changeLanguage(lang)
  return renderToStaticMarkup(<I18nextProvider i18n={i18n}>{ui}</I18nextProvider>)
}

describe('BeneficioMesesGratis (cifras del servidor, es/en/pt)', () => {
  it('Emprendedor con cupo: 2 meses gratis; sin cupo: primer mes gratis', async () => {
    expect(await html('es', <BeneficioMesesGratis dias={60} monto={5900} moneda="CRC" />)).toContain('2 meses gratis, luego ₡5.900/mes')
    expect(await html('es', <BeneficioMesesGratis dias={30} monto={5900} moneda="CRC" />)).toContain('Primer mes gratis, luego ₡5.900/mes')
  })

  it('en y pt traducen el beneficio', async () => {
    expect(await html('en', <BeneficioMesesGratis dias={60} monto={9} moneda="USD" />)).toContain('2 months free, then')
    expect(await html('pt', <BeneficioMesesGratis dias={30} />)).toContain('Primeiro mês grátis, depois a mensalidade do plano')
  })

  it('sin días no muestra nada', async () => {
    expect(await html('es', <BeneficioMesesGratis dias={0} />)).toBe('')
  })
})
