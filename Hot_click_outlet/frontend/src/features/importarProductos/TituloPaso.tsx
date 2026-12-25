import { useEffect, useRef, type ReactNode } from 'react'

/** Título de cada paso. Recibe el foco al aparecer para que teclado y lector de pantalla sigan el cambio. */
export default function TituloPaso({ children }: Readonly<{ children: ReactNode }>) {
  const ref = useRef<HTMLHeadingElement>(null)
  useEffect(() => { ref.current?.focus() }, [])
  return (
    <h2 ref={ref} tabIndex={-1} className="font-display text-[17px] font-bold text-hc-text outline-none">
      {children}
    </h2>
  )
}
