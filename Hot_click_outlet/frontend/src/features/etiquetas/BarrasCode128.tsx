import { useMemo } from 'react'
import { barrasCode128 } from './code128'

type Props = Readonly<{ valor: string; etiquetaAria: string; className?: string }>

/** Código de barras como SVG vectorial: escala sin perder nitidez, también al imprimir o guardar PDF. */
export default function BarrasCode128({ valor, etiquetaAria, className }: Props) {
  const { trazo, modulos } = useMemo(() => {
    const codigo = barrasCode128(valor)
    return { modulos: codigo.modulos, trazo: codigo.barras.map((b) => `M${b.x} 0h${b.ancho}v1h-${b.ancho}z`).join('') }
  }, [valor])
  return (
    <svg
      role="img"
      aria-label={etiquetaAria}
      viewBox={`0 0 ${modulos} 1`}
      preserveAspectRatio="none"
      className={className}
      shapeRendering="crispEdges"
    >
      <path d={trazo} fill="#000" />
    </svg>
  )
}
