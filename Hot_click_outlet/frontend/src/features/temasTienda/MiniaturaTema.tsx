import { useEffect, useRef, useState } from 'react'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import { MarcoTema, PortadaTema, RejillaTema, TarjetaTema } from './PiezasTema'
import type { TemaPerfil } from './temas'

export type ProductoMuestra = { id: string; nombre: string; precio: string; imagenUrl?: string | null }

export type NegocioMuestra = {
  nombre: string
  tagline?: string | null
  logoUrl?: string | null
  portadaUrl?: string | null
  categoria?: string | null
  productos: readonly ProductoMuestra[]
}

const ANCHO_REAL = 390

/** La tienda a 390 px con los datos del negocio, reducida al ancho de la tarjeta. No se puede tocar ni enfocar. */
export default function MiniaturaTema({ tema, apariencia, negocio }: { tema: TemaPerfil; apariencia: AparienciaTienda; negocio: NegocioMuestra }) {
  const marco = useRef<HTMLDivElement>(null)
  const [escala, setEscala] = useState(0.5)

  useEffect(() => {
    const nodo = marco.current
    if (!nodo) return
    const medir = new ResizeObserver(([e]) => setEscala(e.contentRect.width / ANCHO_REAL))
    medir.observe(nodo)
    return () => medir.disconnect()
  }, [])

  return (
    <div ref={marco} className="tt-mini" aria-hidden="true" inert>
      <div style={{ width: ANCHO_REAL, transform: `scale(${escala})`, transformOrigin: '0 0' }}>
        <MarcoTema tema={tema} apariencia={apariencia}>
          <PortadaTema
            tema={tema}
            nombre={negocio.nombre}
            tagline={negocio.tagline}
            logoUrl={negocio.logoUrl}
            portadaUrl={negocio.portadaUrl}
            datos={negocio.categoria ? [negocio.categoria] : []}
          />
          <div className="tt-contenido">
            <RejillaTema tema={tema}>
              {negocio.productos.map((p) => <TarjetaTema key={p.id} tema={tema} nombre={p.nombre} precio={p.precio} imagenUrl={p.imagenUrl} />)}
            </RejillaTema>
          </div>
        </MarcoTema>
      </div>
    </div>
  )
}
