import { useId, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import TiendaPlaceholder from '@/pages/tienda/TiendaPlaceholder'
import { inicialesNegocio } from '@/pages/tienda/tiendaHelpers'
import { srcFondo, type AparienciaTienda } from '@/services/aparienciaTienda'
import type { TemaPerfil } from './temas'
import { variablesTema } from './variablesTema'
import './temasTienda.css'

/** Contenedor del tema. `hc-papel-blanco` lo saca de los remapeos de `html.dark`: el tema trae su propio modo oscuro. */
export function MarcoTema({ tema, apariencia, children }: { tema: TemaPerfil; apariencia: AparienciaTienda; children: ReactNode }) {
  const src = srcFondo(apariencia.fondoUrl, 1200)
  const [fallida, setFallida] = useState<string | null>(null)
  const conFondo = src !== null && src !== fallida
  return (
    <div className="tt hc-papel-blanco" style={variablesTema(tema)} data-tema-tienda={tema.id} data-fondo={conFondo ? '' : undefined}>
      {conFondo && <FondoTema src={src} modo={apariencia.fondoModo} onError={() => setFallida(src)} />}
      {children}
    </div>
  )
}

function FondoTema({ src, modo, onError }: { src: string; modo: AparienciaTienda['fondoModo']; onError: () => void }) {
  const id = useId()
  return (
    <div className="tt-fondo" data-modo={modo} aria-hidden="true">
      <div className="tt-fondo-marco">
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

type PropsPortada = {
  tema: TemaPerfil
  nombre: string
  tagline?: string | null
  logoUrl?: string | null
  portadaUrl?: string | null
  datos?: readonly string[]
  acciones?: ReactNode
  /** En la tienda el nombre es el `h1`; en las miniaturas, texto suelto. */
  comoTitulo?: boolean
}

export function PortadaTema({ tema, nombre, tagline, logoUrl, portadaUrl, datos = [], acciones, comoTitulo = false }: PropsPortada) {
  const Nombre = comoTitulo ? 'h1' : 'p'
  return (
    <section className="tt-portada" data-portada={tema.portada} data-foto={portadaUrl ? '' : undefined}>
      <div className="tt-arte" aria-hidden="true">{portadaUrl ? <img src={portadaUrl} alt="" /> : null}</div>
      <div className="tt-panel">
        <div className="tt-logo" aria-hidden="true">{logoUrl ? <img src={logoUrl} alt="" /> : inicialesNegocio(nombre)}</div>
        <div className="tt-textos">
          <Nombre className="tt-nombre">{nombre}</Nombre>
          {tagline && <p className="tt-tagline">{tagline}</p>}
          {datos.length > 0 && <ul className="tt-datos">{datos.map((d) => <li key={d}>{d}</li>)}</ul>}
        </div>
        {acciones && <div className="tt-acciones">{acciones}</div>}
      </div>
    </section>
  )
}

export function RejillaTema({ tema, children }: { tema: TemaPerfil; children: ReactNode }) {
  return <div className="tt-rejilla" data-rejilla={tema.rejilla}>{children}</div>
}

type PropsTarjeta = {
  tema: TemaPerfil
  nombre: string
  precio: string
  imagenUrl?: string | null
  /** Sin destino (miniaturas) la tarjeta no tiene enlaces. */
  destino?: string
  favorito?: ReactNode
  accion?: ReactNode
}

export function TarjetaTema({ tema, nombre, precio, imagenUrl, destino, favorito, accion }: PropsTarjeta) {
  const foto = imagenUrl
    ? <ImagenLiviana src={imagenUrl} anchos={[160, 240, 320, 480, 640]} sizes="(min-width: 800px) 30vw, 60vw" alt="" />
    : <span><TiendaPlaceholder className="size-12" /></span>
  return (
    <article className="tt-tarjeta" data-tarjeta={tema.tarjeta}>
      {destino
        ? <Link to={destino} className="tt-foto" tabIndex={-1} aria-hidden="true">{foto}</Link>
        : <div className="tt-foto">{foto}</div>}
      {favorito}
      <div className="tt-cuerpo">
        {destino ? <Link to={destino} className="tt-producto">{nombre}</Link> : <p className="tt-producto">{nombre}</p>}
        <div className="tt-pie">
          <p className="tt-precio">{precio}</p>
          {accion}
        </div>
      </div>
    </article>
  )
}
