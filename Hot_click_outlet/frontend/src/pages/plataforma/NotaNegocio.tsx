import { useEffect, useRef, useState } from 'react'
import { consolaService, objetoDe } from './consola'
import { accionNota, ACCIONES_NOTA, notaDe } from './notaAccion'
import { campoLista, texto, type Fila } from './normalizar'
import { TARJETA } from './piezas'

/** Las notas que trae la ficha del negocio (`/admin/consola/tiendas/{id}`). */
export function notasDeFicha(data: unknown): Fila[] {
  return campoLista(objetoDe(data), 'notas')
}

/** Lo guardado solo se aplica en pantalla si el negocio elegido no cambió mientras se enviaba. */
export function sigueElNegocio(alEnviar: string, ahora: string): boolean {
  return alEnviar !== '' && alEnviar === ahora
}

/** El «Quedó en…» solo sale si sigue el mismo negocio; si cambió, no se muestra. */
export function avisoAlGuardar(nombre: string, alEnviar: string, ahora: string): string {
  return sigueElNegocio(alEnviar, ahora) ? `Quedó en ${nombre}.` : ''
}

export function NotaNegocio({ empresaId, negocio, filas, onGuardada }: {
  empresaId: string
  negocio: string
  filas?: Fila[]
  onGuardada?: () => void
}) {
  const [detalle, setDetalle] = useState('')
  const [abierta, setAbierta] = useState(false)
  const [aviso, setAviso] = useState('')
  const [error, setError] = useState('')
  const [errorLectura, setErrorLectura] = useState(false)
  const [ocupado, setOcupado] = useState(false)
  const [propias, setPropias] = useState<Fila[]>([])
  const [marca, setMarca] = useState(0)
  const empresaRef = useRef(empresaId)
  const lista = filas ?? propias

  useEffect(() => { empresaRef.current = empresaId }, [empresaId])

  useEffect(() => {
    setDetalle('')
    setAbierta(false)
    setAviso('')
    setError('')
    setPropias([])
    setErrorLectura(false)
  }, [empresaId])

  useEffect(() => {
    if (filas || !empresaId) return
    let vigente = true
    consolaService.ficha(empresaId)
      .then((respuesta) => {
        if (!vigente) return
        setPropias(notasDeFicha(respuesta.data))
        setErrorLectura(false)
      })
      .catch((err: unknown) => {
        if (!vigente) return
        console.error(err)
        setErrorLectura(true)
      })
    return () => { vigente = false }
  }, [empresaId, filas, marca])

  async function elegir(id: string) {
    const arma = notaDe(id, detalle)
    const nombre = accionNota(id)?.label
    if (!arma || !empresaId || !nombre) return
    const alEnviar = empresaId
    setOcupado(true)
    setAviso('')
    setError('')
    try {
      await consolaService.nota(empresaId, arma.nota, arma.proximaAccion, arma.bandeja)
      onGuardada?.()
      const avisoNuevo = avisoAlGuardar(nombre, alEnviar, empresaRef.current)
      if (!avisoNuevo) return
      setDetalle('')
      setAbierta(false)
      setAviso(avisoNuevo)
      setMarca((valor) => valor + 1)
    } catch (err) {
      console.error(err)
      if (!sigueElNegocio(alEnviar, empresaRef.current)) return
      setError('No se pudo guardar la nota.')
    } finally {
      setOcupado(false)
    }
  }

  return (
    <section className={TARJETA}>
      <h2 className="font-display text-base font-bold">Nota del negocio</h2>
      <p className="mt-1 text-sm font-semibold">{negocio || 'Elegí la tienda en la lista.'}</p>
      <div className="mt-3 grid grid-cols-2 gap-2">
        {ACCIONES_NOTA.map((accion) => (
          <button
            key={accion.id}
            type="button"
            disabled={!empresaId || ocupado}
            onClick={() => void elegir(accion.id)}
            className="rounded-[14px] border border-hc-n-200 bg-hc-surface px-3 py-3 text-left transition-all duration-300 hover:scale-[1.03] hover:border-hc-blue-600 disabled:opacity-60 motion-reduce:transition-none motion-reduce:hover:scale-100"
          >
            <span className="block text-sm font-semibold">{accion.label}</span>
            <span className="mt-1 block text-xs font-normal text-hc-n-600">{accion.accion}</span>
          </button>
        ))}
      </div>
      {abierta ? (
        <label className="mt-3 block text-xs font-semibold text-hc-n-600">
          Detalle
          <textarea
            value={detalle}
            onChange={(e) => setDetalle(e.target.value)}
            className="mt-1 min-h-20 w-full rounded-[12px] border border-hc-n-200 px-3 py-2 text-base font-normal sm:text-sm"
          />
        </label>
      ) : (
        <button type="button" className="mt-3 text-sm font-semibold text-hc-blue-600" onClick={() => setAbierta(true)}>
          Agregar un detalle
        </button>
      )}
      {aviso && <output className="mt-2 block text-sm font-semibold">{aviso}</output>}
      {error && <p role="alert" className="mt-2 text-sm font-semibold text-hc-primary-text">{error}</p>}
      {errorLectura && <p role="alert" className="mt-2 text-sm font-semibold text-hc-primary-text">No se pudieron leer las notas.</p>}
      <ListaNotas filas={lista} />
    </section>
  )
}

function ListaNotas({ filas }: { filas: Fila[] }) {
  if (filas.length === 0) return null
  return (
    <ul className="mt-3 flex flex-col gap-2">
      {filas.slice(0, 4).map((fila) => (
        <li key={texto(fila.id, texto(fila.creada))} className="border-t border-hc-n-200 pt-2 text-sm">
          <p className="font-semibold">{accionNota(texto(fila.bandeja))?.label ?? 'Nota'}</p>
          <p className="text-hc-n-600">{texto(fila.nota)}</p>
        </li>
      ))}
    </ul>
  )
}
