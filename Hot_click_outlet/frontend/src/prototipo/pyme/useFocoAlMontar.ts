import { useEffect, useRef } from 'react'

/** Lleva el foco (teclado y lector de pantalla) al panel que se acaba de abrir. El elemento necesita `tabIndex={-1}`. */
export function useFocoAlMontar<T extends HTMLElement>() {
  const ref = useRef<T | null>(null)
  useEffect(() => {
    ref.current?.focus()
  }, [])
  return ref
}
