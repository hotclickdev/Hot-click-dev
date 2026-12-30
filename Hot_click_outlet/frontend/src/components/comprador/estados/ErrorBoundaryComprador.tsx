import { Component, type ErrorInfo, type ReactNode } from 'react'
import { capturarExcepcion } from '@/utils/sentryDiferido'
import PantallaFalloServidor from './PantallaFalloServidor'
import { crearReferenciaError } from './falloServidorHelpers'
import { esSinConexion } from './conexionHelpers'

type Props = { children: ReactNode }
type Estado = { referencia: string | null; sinRed: boolean }

const recargar = () => globalThis.location.reload()

/**
 * Captura errores de render en rutas del comprador y muestra el fallo del servidor
 * (Figma `45:2322`). La referencia viaja como tag a Sentry para ubicar el evento.
 * Si el error vino de quedarse sin red (p. ej. una pantalla que aún no estaba guardada),
 * dice "Estás sin conexión" en vez de culpar al servidor y recarga sola al volver la señal (QA F1-004).
 */
export default class ErrorBoundaryComprador extends Component<Props, Estado> {
  state: Estado = { referencia: null, sinRed: false }

  static getDerivedStateFromError(error: unknown): Estado {
    return { referencia: crearReferenciaError(), sinRed: esSinConexion(error) }
  }

  componentDidMount() {
    globalThis.addEventListener?.('online', this.alVolverLaRed)
  }

  componentWillUnmount() {
    globalThis.removeEventListener?.('online', this.alVolverLaRed)
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    // Sin red no es un fallo nuestro: no se reporta.
    if (esSinConexion(error)) return
    capturarExcepcion(error, {
      tags: { referencia: this.state.referencia ?? 'sin-referencia' },
      extra: { componentStack: info.componentStack?.slice(0, 300) },
    })
  }

  private readonly alVolverLaRed = () => {
    if (this.state.sinRed) recargar()
  }

  render() {
    const { referencia, sinRed } = this.state
    if (!referencia) return this.props.children
    return <PantallaFalloServidor referencia={referencia} sinRed={sinRed} onReintentar={recargar} />
  }
}
