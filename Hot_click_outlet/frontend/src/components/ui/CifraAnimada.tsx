import { useEffect, useRef, useState } from 'react'
import { avanceCifra, prefiereMenosMovimiento } from '@/utils/movimiento'

const DURACION = 1000

/** Cifra que cuenta de 0 al valor cuando aparece en pantalla. Sin movimiento muestra el valor final de una vez. */
export function Cifra({ valor }: { valor: number }) {
  const ref = useRef<HTMLSpanElement>(null)
  const sinMovimiento = typeof IntersectionObserver === 'undefined' || prefiereMenosMovimiento()
  const [visible, setVisible] = useState(sinMovimiento ? valor : 0)
  const [hecho, setHecho] = useState(sinMovimiento)
  useEffect(() => {
    const el = ref.current
    if (!el || hecho) return undefined
    let raf = 0
    const io = new IntersectionObserver(([e]) => {
      if (!e?.isIntersecting) return
      io.disconnect()
      const ini = performance.now()
      const paso = (ahora: number) => {
        const p = (ahora - ini) / DURACION
        setVisible(Math.round(valor * avanceCifra(p)))
        if (p < 1) raf = requestAnimationFrame(paso)
        else setHecho(true)
      }
      raf = requestAnimationFrame(paso)
    })
    io.observe(el)
    return () => { io.disconnect(); cancelAnimationFrame(raf) }
  }, [valor, hecho])
  return <span ref={ref} className="hc-cifra">{hecho ? valor : visible}</span>
}

/** Un texto traducido con una cifra («15 negocios») donde la cifra cuenta hacia arriba. */
export default function TextoConCifra({ texto, valor }: { texto: string; valor: number }) {
  const i = texto.indexOf(String(valor))
  if (i < 0) return <>{texto}</>
  return <>{texto.slice(0, i)}<Cifra valor={valor} />{texto.slice(i + String(valor).length)}</>
}
