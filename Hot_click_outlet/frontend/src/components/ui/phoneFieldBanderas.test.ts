import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { parseCountry } from 'react-international-phone'
import PhoneField from './PhoneField'
import { BANDERA_VACIA, PHONE_FIELD_COUNTRIES, PHONE_FIELD_FLAGS } from './phoneFieldCountries'

describe('PhoneField sin banderas externas (barrido prod 13-dic)', () => {
  it('cada país del selector tiene su imagen propia data:', () => {
    const conBandera = new Set(PHONE_FIELD_FLAGS.map((f) => f.iso2))
    for (const c of PHONE_FIELD_COUNTRIES) expect(conBandera.has(parseCountry(c).iso2)).toBe(true)
    expect(PHONE_FIELD_FLAGS.every((f) => f.src === BANDERA_VACIA && f.src.startsWith('data:'))).toBe(true)
  })

  it('el campo no pide imágenes a twemoji/cdnjs (la CSP las bloquea)', () => {
    const html = renderToStaticMarkup(createElement(PhoneField, { label: 'Teléfono' }))
    expect(html).toContain('<img')
    expect(html).not.toMatch(/twemoji|cdnjs|https?:\/\//)
    expect(html).toContain('src="data:image/gif')
  })
})
