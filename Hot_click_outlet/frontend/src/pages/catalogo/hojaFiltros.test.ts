import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import HojaFiltros from './HojaFiltros'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (clave: string) => clave }) }))
// El renderizador de servidor no soporta portales: la hoja se cuela inline para poder inspeccionarla
// y `document.body` (el contenedor del portal) solo se evalúa, así que basta con simularlo.
vi.mock('react-dom', () => ({ createPortal: (hijos: ReactNode) => hijos }))
vi.stubGlobal('document', { body: null })

const hoja = () =>
  renderToStaticMarkup(
    createElement(HojaFiltros, {
      abierta: true,
      onCerrar: () => {},
      onLimpiar: () => {},
      cantidad: 7,
      children: null,
    }),
  )

describe('hoja de filtros del catálogo (Figma 26:888)', () => {
  it('mide con dvh para que la barra del celular no la tape', () => {
    const dialogo = hoja().match(/<div[^>]*role="dialog"[^>]*>/)?.[0]
    expect(dialogo).toContain('max-h-[92dvh]')
    expect(dialogo).not.toContain('[92vh]')
  })

  it('el pie suma la zona segura del iPhone sin bajar de 24 px', () => {
    expect(hoja()).toContain('pb-[max(24px,env(safe-area-inset-bottom,0px))]')
  })

  it('«Limpiar todo» tiene área de toque de al menos 44 px', () => {
    const boton = hoja().match(/<button[^>]*>products\.clearAll<\/button>/)?.[0]
    expect(boton).toContain('min-h-[44px]')
    expect(boton).toContain('min-w-[44px]')
    expect(boton).toContain('items-center')
  })
})
