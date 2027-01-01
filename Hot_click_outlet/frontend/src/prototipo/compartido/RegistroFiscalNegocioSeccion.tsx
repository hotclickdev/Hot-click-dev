import { useEffect, useState } from 'react'
import { useToast } from '@/components/ui/Toast'
import { fiscalService } from '@/services/fiscalService'
import useAuthStore from '@/store/authStore'
import { mensajeErrorEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { puedeGestionarCertificado } from '@/pages/admin/mi-empresa/pinCert'
import {
  TEXTO_DECLARACION,
  leerEstadoFiscal,
  mensajePendiente,
  normalizarCedula,
  type EstadoFiscal,
  type SituacionFiscal,
} from '@/utils/fiscal'
import { Campo, Chip } from './ui'
import { AvisoComisionReal } from './AvisoComisionReal'
import { CertificadoNegocioSeccion } from './CertificadoNegocioSeccion'
import {
  FORM_FISCAL_INICIAL,
  bodyInscripcion,
  debeMostrarCertificadoFirma,
  errorRegistroFiscal,
  formDesdeFiscal,
  type FormRegistroFiscal,
} from './registroFiscalNegocioHelpers'

function mensajeEstado(estado: EstadoFiscal | null): string | null {
  if (!estado || estado.situacionFiscal === null) return 'Todavía no declaraste tu situación ante Hacienda.'
  if (estado.situacionFiscal === 'NO_INSCRITO') return 'Declaraste que todavía no hacés facturas electrónicas.'
  if (estado.verificado) return 'Registro fiscal verificado por HotClick.'
  return estado.pendiente ? mensajePendiente(estado.verifAuto) : null
}

/**
 * Registro fiscal pequeño del negocio (cédula, nombre, actividad y correo). Reusa la situación fiscal existente:
 * marcar «Puedo hacer facturas electrónicas» declara INSCRITO o REGIMEN_SIMPLIFICADO, que un ADMIN verifica; declarar
 * no quita el extra de comisión por sí solo. El certificado .p12 y el PIN aparecen solo con esa casilla marcada.
 */
export function RegistroFiscalNegocioSeccion() {
  const toast = useToast()
  const userRole = useAuthStore((s) => s.userRole)
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const impersonando = useAuthStore((s) => s.impersonando)
  const puedeEditar = puedeGestionarCertificado(userRole, rolEquipo, impersonando)
  const [form, setForm] = useState<FormRegistroFiscal>(FORM_FISCAL_INICIAL)
  const [situacion, setSituacion] = useState<SituacionFiscal | null>(null)
  const [estado, setEstado] = useState<EstadoFiscal | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [guardando, setGuardando] = useState(false)
  const [version, setVersion] = useState(0)
  const [sinAcceso, setSinAcceso] = useState(false)

  useEffect(() => {
    let activo = true
    fiscalService
      .miEstado()
      .then(({ data }) => {
        if (!activo) return
        const leido = formDesdeFiscal(data)
        setForm((prev) => (version === 0 ? leido.form : { ...prev, acepta: false }))
        setSituacion(leido.situacion)
        setEstado(leerEstadoFiscal(data))
      })
      .catch((err: unknown) => {
        /* 403: el equipo (no dueño) no recibe datos fiscales; se oculta la sección. Otro error: el formulario queda vacío y el servidor valida al guardar */
        if (activo && (err as { response?: { status?: number } })?.response?.status === 403) setSinAcceso(true)
      })
    return () => {
      activo = false
    }
  }, [version])

  function cambiar<K extends keyof FormRegistroFiscal>(campo: K, valor: FormRegistroFiscal[K]) {
    setForm((prev) => ({ ...prev, [campo]: valor }))
    setError(null)
  }

  async function guardar() {
    const msg = errorRegistroFiscal(form)
    setError(msg)
    if (msg || guardando) return
    setGuardando(true)
    try {
      if (form.puedeFacturar) {
        await fiscalService.yaMeInscribi(bodyInscripcion(form))
        toast({ message: 'Registro fiscal guardado. HotClick lo verifica y te avisamos.', type: 'success' })
      } else if (situacion === null) {
        await fiscalService.declarar('NO_INSCRITO')
        toast({ message: 'Listo, quedó registrado que todavía no hacés facturas electrónicas.', type: 'success' })
      } else {
        toast({ message: 'Tu situación fiscal ya está registrada. Para cambiarla escribinos.', type: 'info' })
      }
      setVersion((v) => v + 1)
    } catch (err: unknown) {
      toast({ message: mensajeErrorEmpresa(err, 'No pudimos guardar el registro fiscal'), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  if (sinAcceso) return null
  const estadoTxt = mensajeEstado(estado)
  const cedulaOk = normalizarCedula(form.cedula) !== null || form.cedula === ''

  return (
    <section className="mt-6 rounded-2xl bg-hc-surface p-5" aria-labelledby="registro-fiscal-titulo">
      <h2 id="registro-fiscal-titulo" className="text-sm font-semibold text-hc-text">Registro fiscal</h2>
      <p className="mb-3 mt-1 text-xs text-hc-muted">
        Son pocos datos. Si marcás que podés hacer facturas, HotClick los verifica con Hacienda y recién ahí se quita el extra de comisión.
      </p>
      {estadoTxt ? <p className="mb-3 text-xs text-hc-muted">{estadoTxt}</p> : null}
      <AvisoComisionReal version={version} />

      <label className="mb-4 flex min-h-11 items-center gap-2 text-sm text-hc-text">
        <input
          type="checkbox"
          checked={form.puedeFacturar}
          disabled={!puedeEditar}
          onChange={(e) => cambiar('puedeFacturar', e.target.checked)}
        />
        Puedo hacer facturas electrónicas
      </label>

      {form.puedeFacturar ? (
        <>
          <p className="mb-2 text-xs font-medium text-hc-muted">Tipo de cédula</p>
          <div className="mb-4 flex flex-wrap gap-2">
            <Chip activo={form.tipoCedula === 'FISICA'} onClick={() => puedeEditar && cambiar('tipoCedula', 'FISICA')}>
              Física
            </Chip>
            <Chip activo={form.tipoCedula === 'JURIDICA'} onClick={() => puedeEditar && cambiar('tipoCedula', 'JURIDICA')}>
              Jurídica
            </Chip>
          </div>
          <Campo
            etiqueta="Número de cédula"
            value={form.cedula}
            onChange={(v) => cambiar('cedula', v)}
            readOnly={!puedeEditar}
            errorMensaje={cedulaOk ? null : 'Revisá el número'}
          />
          <Campo
            etiqueta="Nombre o razón social (como en Hacienda)"
            value={form.nombre}
            onChange={(v) => cambiar('nombre', v)}
            readOnly={!puedeEditar}
          />
          <Campo
            etiqueta="Actividad económica"
            value={form.actividad}
            onChange={(v) => cambiar('actividad', v)}
            readOnly={!puedeEditar}
          />
          <Campo
            etiqueta="Correo para facturas"
            type="email"
            value={form.correo}
            onChange={(v) => cambiar('correo', v)}
            readOnly={!puedeEditar}
          />
          <p className="mb-2 text-xs font-medium text-hc-muted">¿Cómo tributás?</p>
          <div className="mb-4 flex flex-wrap gap-2">
            <Chip activo={form.regimen === 'INSCRITO'} onClick={() => puedeEditar && cambiar('regimen', 'INSCRITO')}>
              Inscrito
            </Chip>
            <Chip
              activo={form.regimen === 'REGIMEN_SIMPLIFICADO'}
              onClick={() => puedeEditar && cambiar('regimen', 'REGIMEN_SIMPLIFICADO')}
            >
              Régimen Simplificado
            </Chip>
          </div>
          <label className="mb-3 flex items-start gap-2 text-xs text-hc-muted">
            <input
              type="checkbox"
              className="mt-0.5"
              checked={form.acepta}
              disabled={!puedeEditar}
              onChange={(e) => cambiar('acepta', e.target.checked)}
            />
            <span>{TEXTO_DECLARACION}</span>
          </label>
        </>
      ) : null}

      {error ? <p role="alert" className="mb-3 text-xs text-red-400">{error}</p> : null}
      {puedeEditar ? (
        <button
          type="button"
          disabled={guardando}
          onClick={() => { void guardar() }}
          className="rounded-xl px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
          style={{ backgroundColor: 'var(--hc-primary-boton)' }}
        >
          {guardando ? 'Guardando…' : 'Guardar registro fiscal'}
        </button>
      ) : (
        <p className="text-xs text-hc-muted">Solo el propietario del negocio puede cambiar el registro fiscal.</p>
      )}

      {debeMostrarCertificadoFirma(form) ? (
        <div className="mt-2">
          <p className="mt-4 text-xs text-hc-muted">
            Paso opcional: para emitir facturas desde HotClick subí tu certificado de firma y su PIN.
          </p>
          <CertificadoNegocioSeccion />
        </div>
      ) : null}
    </section>
  )
}
