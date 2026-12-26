import { useMemo, useState } from 'react'
import { PALETAS_SUGERIDAS, aplicarPaleta, coloresValidos, type ColoresMarca } from '../colores'
import SeccionColores from '../SeccionColores'
import VistaPreviaTienda from '../VistaPreviaTienda'
import SelectorEstiloTienda from '@/pages/tienda/SelectorEstiloTienda'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import type { Producto } from '@/types/producto'

/**
 * Galería local (`/galeria-apariencia.html`, solo en `pnpm dev`): colores, patrón y vista previa con datos de ejemplo, sin servidor.
 * Parámetros: `?paleta=<id>`, `?estilo=<clave>`, `?fondo=cubrir|mosaico` (necesita VITE_APARIENCIA_SIMULADA=true), `?oscuro=1`.
 */
const consulta = new URLSearchParams(location.search)

const PRODUCTOS = [
  ['Café tostado medio', 5200], ['Galletas de avena', 2400], ['Mermelada de guayaba', 3800], ['Pan de banano', 3000], ['Cacao en polvo', 4500], ['Miel de abeja', 6200],
].map(([nombre, precio], i) => ({ id: i + 1, nombre, precio, precioVenta: precio, stock: 8 }) as unknown as Producto)

/** Imagen de fondo de prueba: un PNG dibujado en el navegador, con la forma `data:image/png` que acepta la simulación. */
function fondoPrueba(): string {
  const lienzo = document.createElement('canvas')
  lienzo.width = 320
  lienzo.height = 320
  const c = lienzo.getContext('2d')!
  const g = c.createLinearGradient(0, 0, 320, 320)
  g.addColorStop(0, '#2b6c8f')
  g.addColorStop(1, '#c06a4a')
  c.fillStyle = g
  c.fillRect(0, 0, 320, 320)
  c.fillStyle = 'rgba(255,255,255,0.25)'
  for (let i = 0; i < 12; i++) c.fillRect((i * 97) % 300, (i * 53) % 300, 40, 40)
  return lienzo.toDataURL('image/png')
}

const MODO = consulta.get('fondo')
const PALETA_INICIAL = PALETAS_SUGERIDAS.find((p) => p.id === consulta.get('paleta')) ?? PALETAS_SUGERIDAS[0]

export default function Galeria() {
  const [colores, setColores] = useState<ColoresMarca>(aplicarPaleta(PALETA_INICIAL))
  const [estilo, setEstilo] = useState(consulta.get('estilo') ?? '')
  const apariencia = useMemo<AparienciaTienda>(() => ({ fondoUrl: MODO ? fondoPrueba() : null, fondoModo: MODO === 'mosaico' ? 'mosaico' : 'cubrir' }), [])
  const base = aplicarPaleta(PALETAS_SUGERIDAS[0])
  return (
    <main className="mx-auto grid max-w-[1360px] gap-6 p-4 xl:grid-cols-[minmax(0,1fr)_520px] xl:items-start">
      <div className="flex min-w-0 flex-col gap-6">
        <SeccionColores colores={colores} onCambiar={setColores} />
        <section className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
          <SelectorEstiloTienda valor={estilo} onCambiar={setEstilo} nombreNegocio="Café La Loma" categoria="Cafetería" conVistaPrevia={false} />
        </section>
      </div>
      <VistaPreviaTienda
        apariencia={apariencia}
        empresa={{
          nombreComercial: 'Café La Loma', tagline: 'PRUEBA QA: del cafetal a tu taza', categoriaNegocio: 'Cafetería', zonaEnvio: 'todo el país',
          descripcion: 'PRUEBA QA. Negocio familiar con entregas en todo el país.', estiloTienda: estilo, ...coloresValidos(colores, base),
        }}
        productos={PRODUCTOS}
      />
    </main>
  )
}
