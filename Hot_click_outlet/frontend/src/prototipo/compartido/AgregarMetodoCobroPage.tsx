import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import FormularioPorPasos from './FormularioPorPasos'
import type { PasoFormulario } from './formularioPorPasosHelpers'
import CampoDatoCobro from './CampoDatoCobro'
import {
  cargarMetodosCobro,
  cuentaCobroEditable,
  crearMetodoCobro,
  solicitarCambioMetodoCobro,
  type TipoMetodoCobro,
  validarDatoMetodo,
} from './metodosCobroDatos'
import { EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { rutaCuentaConPestana } from '@/features/cuentaPlan/cuentaPlanPestanas'
import RevisionMetodoCobro from './motion/RevisionMetodoCobro'

const PASOS_ALTA: readonly PasoFormulario[] = [
  { id: 'datos', titulo: 'Datos de la cuenta' },
  { id: 'confirmar', titulo: 'Revisá los datos' },
]

const PASOS_EDIT: readonly PasoFormulario[] = [
  { id: 'datos', titulo: 'Datos de la cuenta' },
  { id: 'confirmar', titulo: 'Revisá los datos' },
]

type Props = Readonly<{
  volverA: string
  rutaExito?: string
  soloFormulario?: boolean
}>

/**
 * Wizard de método de cobro: alta inmediata (solo IBAN) o cambio en revisión.
 */
export function AgregarMetodoCobroPage({
  volverA,
  rutaExito,
  soloFormulario = false,
}: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const toast = useToast()
  const [params] = useSearchParams()
  const idEditar = params.get('editar')
  const editando = Boolean(idEditar)
  const pasos = editando ? PASOS_EDIT : PASOS_ALTA
  const [paso, setPaso] = useState(0)
  const [tipo, setTipo] = useState<TipoMetodoCobro | null>(idEditar ? null : 'iban')
  const [dato, setDato] = useState('')
  const [guardando, setGuardando] = useState(false)
  const [cargandoEdit, setCargandoEdit] = useState(editando)
  const [bloqueado, setBloqueado] = useState<string | null>(null)
  const idPaso = pasos[paso]?.id
  const destino = rutaExito ?? volverA

  useEffect(() => {
    if (!idEditar) return
    let vivo = true
    void cargarMetodosCobro()
      .then((carga) => {
        if (!vivo) return
        if (carga.fuente === 'sin-acceso') {
          setBloqueado(t('metodosCobro.sinAcceso'))
          return
        }
        const actual = carga.metodos.find((m) => m.id === idEditar)
        if (!actual) {
          setBloqueado('No encontramos esa cuenta.')
          return
        }
        if (!cuentaCobroEditable(actual.tipo) || actual.enRevision) {
          setBloqueado(
            actual.enRevision
              ? 'Este método ya está en revisión.'
              : 'Las cuentas tarjeta no se editan. Agregá una cuenta IBAN.',
          )
          return
        }
        setTipo(actual.tipo)
      })
      .finally(() => {
        if (vivo) setCargandoEdit(false)
      })
    return () => { vivo = false }
  }, [idEditar, t])

  function validar(i: number): string | null {
    const id = pasos[i]?.id
    if (id === 'datos' && tipo) return validarDatoMetodo(tipo, dato)
    return null
  }

  async function guardar() {
    if (!tipo) return
    setGuardando(true)
    try {
      if (idEditar) {
        await solicitarCambioMetodoCobro(idEditar, tipo, dato)
        toast({ message: 'Cambio enviado a revisión', type: 'success' })
      } else {
        await crearMetodoCobro(tipo, dato)
        toast({ message: 'Método de cobro guardado', type: 'success' })
      }
      navigate(destino)
    } catch {
      toast({
        message: idEditar ? 'No se pudo enviar el cambio' : 'No se pudo guardar el método de cobro',
        type: 'error',
      })
    } finally {
      setGuardando(false)
    }
  }

  const indiceDatos = pasos.findIndex((p) => p.id === 'datos')

  if (cargandoEdit) {
    return <p className="text-[13px] text-hc-muted">Cargando cuenta…</p>
  }
  if (bloqueado) {
    return <p className="text-sm text-hc-muted">{bloqueado}</p>
  }

  const wizard = (
    <FormularioPorPasos
      pasos={pasos}
      pasoActual={paso}
      onPasoChange={setPaso}
      validarPaso={validar}
      onFinalizar={guardar}
      etiquetaFinal={editando ? 'Enviar a revisión' : 'Guardar método'}
      enviando={guardando}
    >
      {idPaso === 'datos' && tipo ? (
        <CampoDatoCobro tipo={tipo} value={dato} onChange={setDato} />
      ) : null}
      {idPaso === 'confirmar' && tipo ? (
        <RevisionMetodoCobro
          tipo={tipo}
          dato={dato}
          onEditar={() => setPaso(indiceDatos < 0 ? 0 : indiceDatos)}
        />
      ) : null}
    </FormularioPorPasos>
  )

  if (soloFormulario) return wizard

  return (
    <main className="px-5 pb-8 pt-[60px] md:max-w-[760px] md:px-12 md:py-12 md:pt-12">
      <EncabezadoPagina
        titulo={editando ? 'Editar método de cobro' : 'Agregar método de cobro'}
        volverA={volverA}
      />
      {wizard}
    </main>
  )
}

export default function AgregarMetodoCobroSellerPage() {
  const ruta = useSellerRuta()
  const destinoCobros = rutaCuentaConPestana(ruta(), 'cobro')
  return <AgregarMetodoCobroPage volverA={destinoCobros} rutaExito={destinoCobros} />
}
