import { create } from 'zustand'
import {
  FalloAsesor, cargarHistorial, cargarUso, cuotaAgotada, preguntarAsesor, type MotivoFallo, type UsoAsesor,
} from './asesorApi'
import type { AccionAsesor, CifraAsesor, EventoAsesor } from './asesorSse'
import { pideSoporte } from './asesorTexto'

export type MensajeAsesor = {
  id: number
  rol: 'user' | 'assistant'
  texto: string
  /** `tema`: rechazo por tema. `caso`: ticket creado (`texto` = número). `detenida`: la persona tocó «Parar». */
  tipo: 'normal' | 'tema' | 'error' | 'caso' | 'detenida'
  cifras?: CifraAsesor[]
  acciones?: AccionAsesor[]
  /** Solo en `error`: motivo cuando el servidor no mandó un texto, y la pregunta para reintentar. */
  motivo?: MotivoFallo
  pregunta?: string
  /** Llegó en esta visita: se escribe con ritmo. Se apaga al terminar para no repetir el efecto al reabrir. */
  escribiendo?: boolean
}

/** Tras dos fallos seguidos o dos «No me ayudó» se ofrece soporte (propuesta 6b). */
const INTENTOS_ANTES_DE_SOPORTE = 2
const MAX_EN_PANTALLA = 20

type Datos = {
  abierto: boolean
  /** Usuario y negocio dueños de la conversación; si cambian, se borra todo. */
  clave: string | null
  cargado: boolean
  cargando: boolean
  mensajes: MensajeAsesor[]
  borrador: string
  enviando: boolean
  paso: string
  uso: UsoAsesor | null
  fallos: number
  sinAyuda: number
  soporteAbierto: boolean
  resumenSoporte: string
}

type Acciones = {
  abrir: () => void
  cerrar: () => void
  asegurarSesion: (clave: string) => void
  cargarInicio: () => Promise<void>
  setBorrador: (texto: string) => void
  enviar: (texto: string) => Promise<void>
  reintentar: (idError: number) => Promise<void>
  parar: () => void
  terminarEscritura: (id: number) => void
  noAyudo: () => void
  cerrarSoporte: () => void
  setResumenSoporte: (texto: string) => void
  casoCreado: (numero: string) => void
}

const VACIO: Datos = {
  abierto: false, clave: null, cargado: false, cargando: false, mensajes: [], borrador: '', enviando: false, paso: '',
  uso: null, fallos: 0, sinAyuda: 0, soporteAbierto: false, resumenSoporte: '',
}

let ultimoId = 0
const nuevoId = () => ++ultimoId
let enCurso: AbortController | null = null

const recortar = (m: MensajeAsesor[]) => m.slice(-MAX_EN_PANTALLA)

/** Última pregunta real (no «quiero hablar con una persona») como punto de partida del resumen. */
function resumenInicial(mensajes: MensajeAsesor[]): string {
  return mensajes.filter((m) => m.rol === 'user' && !pideSoporte(m.texto)).at(-1)?.texto ?? ''
}

const useAsesorStore = create<Datos & Acciones>()((set, get) => {
  const agregar = (m: Omit<MensajeAsesor, 'id'>) => {
    const id = nuevoId()
    set((s) => ({ mensajes: recortar([...s.mensajes, { ...m, id }]) }))
    return id
  }
  const cambiar = (id: number, cambio: (m: MensajeAsesor) => Partial<MensajeAsesor>) => set((s) => ({
    mensajes: s.mensajes.map((m) => (m.id === id ? { ...m, ...cambio(m) } : m)),
  }))
  const ofrecerSoporte = () => set((s) => ({
    soporteAbierto: true,
    resumenSoporte: s.resumenSoporte || resumenInicial(s.mensajes),
  }))

  async function responder(pregunta: string) {
    const control = new AbortController()
    enCurso = control
    set({ enviando: true, paso: '' })
    let id: number | null = null
    let error: { texto: string; motivo?: MotivoFallo } | null = null
    let tipo: MensajeAsesor['tipo'] = 'normal'
    const extras: Pick<MensajeAsesor, 'cifras' | 'acciones'> = {}

    const alEvento = (e: EventoAsesor) => {
      if (control.signal.aborted) return
      if (e.tipo === 'paso') set({ paso: e.texto })
      else if (e.tipo === 'tema') tipo = 'tema'
      else if (e.tipo === 'cifras') extras.cifras = e.cifras
      else if (e.tipo === 'accion') extras.acciones = [...(extras.acciones ?? []), e.accion].slice(0, 3)
      else if (e.tipo === 'error') error = { texto: e.texto }
      else if (e.tipo === 'delta') {
        if (id === null) id = agregar({ rol: 'assistant', texto: e.texto, tipo, escribiendo: true })
        else cambiar(id, (m) => ({ texto: m.texto + e.texto }))
      }
      if (id !== null) cambiar(id, () => ({ ...extras }))
    }

    try {
      await preguntarAsesor(pregunta, control.signal, alEvento)
      if (id === null && !error) error = { texto: '', motivo: 'general' }
    } catch (err: unknown) {
      error = { texto: '', motivo: err instanceof FalloAsesor ? err.motivo : 'conexion' }
    }
    // Se cambió de sesión o se tocó «Parar»: quien abortó ya dejó el estado como debe quedar.
    if (control.signal.aborted) return

    const uso = await cargarUso().catch(() => get().uso)
    if (control.signal.aborted) return
    enCurso = null
    const fallo = error as { texto: string; motivo?: MotivoFallo } | null
    set({ enviando: false, paso: '', uso, fallos: fallo && !cuotaAgotada(uso) ? get().fallos + 1 : 0 })
    if (!fallo) return
    agregar({ rol: 'assistant', tipo: 'error', texto: fallo.texto, motivo: fallo.motivo, pregunta })
    if (get().fallos >= INTENTOS_ANTES_DE_SOPORTE) ofrecerSoporte()
  }

  return {
    ...VACIO,
    abrir: () => set({ abierto: true }),
    cerrar: () => set({ abierto: false }),
    asegurarSesion: (clave) => {
      if (get().clave === clave) return
      enCurso?.abort()
      enCurso = null
      // La primera vez conserva `abierto`: un enlace viejo a «Consultas» pudo abrirlo antes de montar el panel.
      set({ ...VACIO, clave, abierto: get().clave === null && get().abierto })
    },
    cargarInicio: async () => {
      if (get().cargado) return
      const { clave } = get()
      set({ cargado: true, cargando: true })
      const [uso, historial] = await Promise.all([
        cargarUso().catch(() => null),
        cargarHistorial().catch(() => []),
      ])
      if (get().clave !== clave) return
      set((s) => ({
        cargando: false,
        uso: uso ?? s.uso,
        mensajes: s.mensajes.length > 0 ? s.mensajes : recortar(historial.map((f) => ({
          id: nuevoId(), rol: f.rol === 'user' ? 'user' : 'assistant', texto: f.contenido, tipo: 'normal',
        }))),
      }))
    },
    setBorrador: (borrador) => set({ borrador }),
    enviar: async (texto) => {
      const pregunta = texto.trim()
      if (!pregunta || get().enviando || cuotaAgotada(get().uso)) return
      set({ borrador: '' })
      agregar({ rol: 'user', texto: pregunta, tipo: 'normal' })
      if (pideSoporte(pregunta)) ofrecerSoporte()
      else await responder(pregunta)
    },
    reintentar: async (idError) => {
      const pregunta = get().mensajes.find((m) => m.id === idError)?.pregunta
      if (!pregunta || get().enviando) return
      set((s) => ({ mensajes: s.mensajes.filter((m) => m.id !== idError) }))
      await responder(pregunta)
    },
    parar: () => {
      if (!get().enviando) return
      enCurso?.abort()
      enCurso = null
      set({ enviando: false, paso: '' })
      agregar({ rol: 'assistant', texto: '', tipo: 'detenida' })
    },
    terminarEscritura: (id) => cambiar(id, () => ({ escribiendo: false })),
    noAyudo: () => {
      set((s) => ({ sinAyuda: s.sinAyuda + 1 }))
      if (get().sinAyuda >= INTENTOS_ANTES_DE_SOPORTE) ofrecerSoporte()
    },
    cerrarSoporte: () => set({ soporteAbierto: false, resumenSoporte: '', fallos: 0, sinAyuda: 0 }),
    setResumenSoporte: (resumenSoporte) => set({ resumenSoporte }),
    casoCreado: (numero) => {
      get().cerrarSoporte()
      agregar({ rol: 'assistant', tipo: 'caso', texto: numero })
    },
  }
})

export default useAsesorStore
