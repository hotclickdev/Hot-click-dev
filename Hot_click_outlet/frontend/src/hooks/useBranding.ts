import { useEffect, useState } from 'react'
import api from '@/services/api'
import { cumpleContraste } from '@/utils/contraste'

const GOOGLE_FONTS_SAFE = new Set(['Inter', 'Poppins', 'Roboto', 'Nunito', 'Montserrat', 'Raleway', 'Lato', 'Open Sans'])

export type BrandingPublico = {
  colorPrimario?: string
  colorSecundario?: string
  colorAcento?: string
  fontFamilia?: string
  faviconUrl?: string
}

let cached: BrandingPublico | null = null

function esBranding(data: unknown): data is BrandingPublico {
  return !!data && typeof data === 'object'
}

/**
 * Fetches public branding for the tenant (by slug or default) and applies
 * CSS custom properties to :root so the entire app picks up tenant colors.
 * Returns the branding object so components can read individual values.
 */
export function useBranding(slug?: string) {
  const [branding, setBranding] = useState<BrandingPublico | null>(cached)

  useEffect(() => {
    if (cached) { applyBranding(cached); return }
    const url = slug ? `/public/branding?slug=${encodeURIComponent(slug)}` : '/public/branding'
    api.get(url).then(({ data }) => {
      if (!esBranding(data)) return
      cached = data
      setBranding(data)
      applyBranding(data)
    }).catch((err: unknown) => { console.error('[useBranding] branding', err) })
  }, [slug])

  return branding
}

/** Fondos de página de ambos modos: un acento solo pisa el token si se lee en los dos (4,5:1). */
const FONDOS_PAGINA = ['#F8F9FB', '#14171C'] as const

export function applyBranding(b: BrandingPublico | null | undefined) {
  if (!b) return
  const root = document.documentElement

  if (b.colorPrimario)   root.style.setProperty('--hc-brand-primary',   b.colorPrimario)
  if (b.colorSecundario) root.style.setProperty('--hc-brand-secondary',  b.colorSecundario)
  if (b.colorAcento && cumpleContraste(b.colorAcento, FONDOS_PAGINA)) root.style.setProperty('--hc-accent', b.colorAcento)
  if (b.colorPrimario)   root.style.setProperty('--hc-accent-store',     b.colorPrimario)

  const font = b.fontFamilia && GOOGLE_FONTS_SAFE.has(b.fontFamilia) ? b.fontFamilia : 'Inter'
  loadGoogleFont(font)
  root.style.setProperty('--hc-font', `'${font}', system-ui, sans-serif`)

  if (b.faviconUrl) {
    let link = document.querySelector<HTMLLinkElement>("link[rel~='icon']")
    if (!link) { link = document.createElement('link'); link.rel = 'icon'; document.head.appendChild(link) }
    link.href = b.faviconUrl
  }
}

function loadGoogleFont(family: string) {
  const id = `gf-${family.replaceAll(/\s+/g, '-').toLowerCase()}`
  if (document.getElementById(id)) return
  const link = document.createElement('link')
  link.id   = id
  link.rel  = 'stylesheet'
  link.href = `https://fonts.googleapis.com/css2?family=${encodeURIComponent(family)}:wght@400;500;600;700&display=swap`
  document.head.appendChild(link)
}

/** Call this to bust the cache (e.g. after saving branding in admin). */
export function invalidateBrandingCache() { cached = null }
