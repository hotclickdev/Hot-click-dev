import { useId } from 'react'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import './fondoTienda.css'

type Props = {
  src: string
  modo: AparienciaTienda['fondoModo']
  onError: () => void
}

/**
 * Imagen de fondo de la tienda pública. Va detrás del contenido (`z-index: -1` dentro de un contenedor `relative isolate`), con un velo del color de la página. */
export default function FondoTienda({ src, modo, onError }: Props) {
  const id = useId()
  return (
    <div className="hc-fondo-tienda" data-modo={modo} aria-hidden="true">
      <div className="hc-fondo-tienda-marco">
        {modo === 'cubrir' ? <img src={src} alt="" onError={onError} /> : (
          <svg>
            <pattern id={id} width="220" height="220" patternUnits="userSpaceOnUse">
              <image href={src} width="220" height="220" preserveAspectRatio="xMidYMid slice" onError={onError} />
            </pattern>
            <rect width="100%" height="100%" fill={`url(#${id})`} />
          </svg>
        )}
      </div>
    </div>
  )
}
