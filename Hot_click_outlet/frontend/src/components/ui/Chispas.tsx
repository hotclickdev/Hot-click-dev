const ANGULOS = [0, 60, 120, 180, 240, 300, 30, 210]

/** Chispas pequeñas que salen del corazón al marcar un favorito. Se monta solo en ese momento; decorativo. */
export default function Chispas() {
  return (
    <span aria-hidden="true" className="pointer-events-none absolute inset-0">
      {ANGULOS.map((a) => <span key={a} className="hc-chispa" style={{ '--a': `${a}deg` } as React.CSSProperties} />)}
    </span>
  )
}
