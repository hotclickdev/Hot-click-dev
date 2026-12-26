import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { adminBillingService } from '@/services/adminBillingService'
import { auditoriaAdminService } from '@/services/auditoriaAdminService'
import { adminService } from '@/services/orderService'
import { consolaService, objetoDe } from './consola'
import useAuthStore from '@/store/authStore'
import type { AuthResponse } from '@/types/auth'
import { prefijoPorPlan } from '@/utils/planPaths'
import { filasDe, texto, type Fila } from './normalizar'
import { CambioPlan } from './CambioPlan'
import { NotaNegocio } from './NotaNegocio'
import FiscalVerificacion from './FiscalVerificacion'
import ComisionOnvoPanel from './ComisionOnvoPanel'
import { HojaConfirmacion } from './HojaConfirmacion'
import { ETIQUETA_DESTACADO, ETIQUETA_SIN_DESTACAR, PRECIO_DESTACADO, confirmacionDestacado, textoDesde, textoOrden } from './destacados'
import { aprobacionService } from '@/services/aprobacionService'
import { cuentaAprobadaDe, esPendienteAprobacion, mensajeConfirmarAprobacion, puedeActivar } from './fichaAprobacion'
import { Aviso, BOTON_AZUL, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, FilaSalud, ListaSalud, Metrica, Resumen, Segmento, TARJETA, TITULO } from './piezas'
import { estadoCatalogo, estadoNegocio, textoPlan } from './textos'
import { formatPrice } from '@/utils/format'

function colones(valor: unknown): string {
  const crudo = typeof valor === 'number' ? valor : Number(texto(valor, ''))
  if (!texto(valor, '') || !Number.isFinite(crudo)) return '—'
  return formatPrice(crudo)
}
const BLOQUES = [
  { id: 'productos', label: 'Inventario' },
  { id: 'pedidos', label: 'Pedidos' },
  { id: 'equipo', label: 'Equipo' },
  { id: 'historia', label: 'Historia' },
  { id: 'membresia', label: 'Membresía' },
  { id: 'sancion', label: 'Sanción' },
]

export function FichaTienda({ id, alCambiar }: { id: string; alCambiar?: () => void }) {
  const [fila, setFila] = useState<Fila | null>(null)
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  const [mensaje, setMensaje] = useState('')

  function cargar() {
    setEstado('carga')
    adminService.getEmpresa(id)
      .then((respuesta) => {
        const data = respuesta.data
        setFila(data && typeof data === 'object' && !Array.isArray(data) ? data as Fila : null)
        setEstado('listo')
      })
      .catch((err: unknown) => {
        console.error(err)
        setMensaje('No se pudo abrir la ficha.')
        setEstado('error')
      })
  }

  useEffect(() => { cargar() }, [id])

  if (estado === 'carga') return <Carga />
  if (estado === 'error' || !fila) return <Aviso>{mensaje || 'No se pudo abrir la ficha.'}</Aviso>
  return <Cuerpo id={id} fila={fila} onCambio={() => { cargar(); alCambiar?.() }} />
}

function Cuerpo({ id, fila, onCambio }: { id: string; fila: Fila; onCambio: () => void }) {
  const [bloque, setBloque] = useState('productos')
  // La verificación fiscal (aprobar o rechazar) es solo de ADMIN; el backend también lo exige.
  const esAdmin = useAuthStore((s) => s.userRole) === 'ADMIN'
  const nombre = texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'Negocio'))
  return (
    <div className="flex min-w-0 flex-col gap-3.5">
      <div className="grid gap-1">
        <p className="text-[13px] text-hc-n-600">Tiendas / Ficha</p>
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="font-display text-2xl font-extrabold leading-[30px] text-hc-n-900">{nombre}</h1>
          <Chip tono={estadoNegocio(texto(fila.estadoEmpresa)).tono}>{estadoNegocio(texto(fila.estadoEmpresa, '—')).texto}</Chip>
          <Chip tono="azul">{textoPlan(texto(fila.plan, texto(fila.planSaas, 'Sin plan')))}</Chip>
        </div>
      </div>
      <Resumen etiqueta="Cifras de la tienda">
        <Metrica etiqueta="Productos" valor={texto(fila.totalProductos, '—')} />
        <Metrica etiqueta="Pedidos" valor={texto(fila.totalPedidos, '—')} />
        <Metrica etiqueta="Ventas" valor={colones(fila.totalVentas)} />
        <Metrica etiqueta="Personas" valor={texto(fila.totalUsuarios, '—')} />
      </Resumen>
      <Cuenta id={id} fila={fila} onCambio={onCambio} />
      {esAdmin && <ComisionOnvoPanel id={id} />}
      <NotaNegocio empresaId={id} negocio={nombre} />
      <Trabada id={id} />
      <Segmento opciones={esAdmin ? [...BLOQUES, { id: 'fiscal', label: 'Datos fiscales' }] : BLOQUES} valor={bloque} onChange={setBloque} etiqueta="Secciones de la ficha" />
      {bloque === 'fiscal' && esAdmin && <FiscalVerificacion id={id} alCambiar={onCambio} />}
      {bloque === 'historia' && <Historia id={id} />}
      {bloque === 'membresia' && <Membresia id={id} />}
      {bloque === 'sancion' && <Sancion id={id} />}
      {bloque !== 'historia' && bloque !== 'membresia' && bloque !== 'sancion' && bloque !== 'fiscal' && <Bloque id={id} bloque={bloque} />}
    </div>
  )
}

function Cuenta({ id, fila, onCambio }: { id: string; fila: Fila; onCambio: () => void }) {
  const navigate = useNavigate()
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const plan = texto(fila.plan, texto(fila.planSaas, 'EMPRENDEDOR'))
  const visible = fila.visibilidadPublica === true
  const catalogo = estadoCatalogo(fila)
  const destacado = fila.destacado === true
  const puedeDestacar = visible && texto(fila.estadoEmpresa).toUpperCase() === 'ACTIVO'
  const [confirmarDestacado, setConfirmarDestacado] = useState(false)
  const cerrarConfirmacion = useCallback(() => setConfirmarDestacado(false), [])

  async function cambiarEstado(estadoEmpresa: string) {
    if ((estadoEmpresa === 'SUSPENDIDO' || estadoEmpresa === 'INACTIVO') && motivo.trim().length < 3) {
      setError('Escribí el motivo antes de suspender o inactivar.')
      return
    }
    await correr(async () => {
      await adminService.setEmpresaEstado(id, estadoEmpresa, motivo.trim() || undefined)
      setMotivo('')
    }, onCambio, setError, setOcupado, 'No se pudo cambiar el estado.')
  }

  const pendiente = esPendienteAprobacion(fila.estadoEmpresa)
  const negocio = texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'la tienda'))

  const activable = puedeActivar(fila.estadoEmpresa)
  const [aprobacion, setAprobacion] = useState<{ reactivar: boolean; texto: string } | null>(null)
  const cerrarAprobacion = useCallback(() => setAprobacion(null), [])

  /**
   * Aprobar (pendiente) o reactivar (suspendida o inactiva): misma ruta que Moderación (correo + Telegram). Se
   * confirma con la hoja propia de la consola, no con `confirm()` del navegador (QA C-22).
   */
  async function pedirAprobacion(reactivar: boolean) {
    if (!activable) return
    await correr(async () => {
      const cuenta = await aprobacionService.cuentaCobroEmpresa(id).then(cuentaAprobadaDe).catch(() => false)
      setAprobacion({ reactivar, texto: mensajeConfirmarAprobacion(negocio, cuenta, reactivar) })
    }, () => {}, setError, setOcupado, 'No se pudo aprobar el negocio.')
  }

  return (
    <div className="grid gap-3 lg:grid-cols-2">
      {pendiente && (
        <div className={`${TARJETA} lg:col-span-2`}>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className={TITULO}>Pendiente de aprobación</h2>
            <Chip tono="aviso">Pendiente</Chip>
          </div>
          <p className="mt-1 text-sm text-hc-n-600">Al aprobarlo se publica y el vendedor recibe el aviso.</p>
          <button type="button" className={`${BOTON_PRIMARIO} mt-3`} disabled={ocupado} onClick={() => void pedirAprobacion(false)}>
            Aprobar negocio
          </button>
        </div>
      )}
      <CambioPlan
        id={id}
        planActual={plan}
        negocio={texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'la tienda'))}
        telefonoEmpresa={texto(fila.telefonoEmpresa)}
        ocupado={ocupado}
        setOcupado={setOcupado}
        setError={setError}
        onCambio={onCambio}
      />
      <div className={TARJETA}>
        <div className="flex items-start justify-between gap-2">
          <h2 className={TITULO}>Catálogo</h2>
          <Chip tono={catalogo.tono}>{catalogo.texto}</Chip>
        </div>
        <p className="mt-1 text-sm text-hc-n-600">{catalogo.ayuda}</p>
        <button type="button" className={`${BOTON_SECUNDARIO} mt-3`} disabled={ocupado} onClick={() => void correr(
          () => adminService.setEmpresaVisibilidad(id, !visible),
          onCambio, setError, setOcupado, 'No se pudo cambiar la visibilidad.',
        )}>{visible ? 'Ocultar catálogo' : 'Mostrar catálogo'}</button>
        {!visible && fila.ocultaPorPlataforma !== true && (
          <>
            <p className="mt-2 text-xs text-hc-n-600">Hoy el dueño puede volver a publicarla. Si querés mantenerla oculta, bloqueá la publicación.</p>
            <button type="button" className={`${BOTON_SECUNDARIO} mt-2`} disabled={ocupado} onClick={() => void correr(
              () => adminService.setEmpresaVisibilidad(id, false),
              onCambio, setError, setOcupado, 'No se pudo bloquear la publicación.',
            )}>Bloquear publicación</button>
          </>
        )}
      </div>
      <div className={TARJETA}>
        <div className="flex items-start justify-between gap-2">
          <h2 className={TITULO}>Destacar en el inicio</h2>
          <Chip tono={destacado ? 'azul' : 'neutro'}>{destacado ? ETIQUETA_DESTACADO : ETIQUETA_SIN_DESTACAR}</Chip>
        </div>
        <p className="mt-1 text-sm text-hc-n-600">Publicidad paga: el negocio aparece en el carrusel «Negocio destacado» del inicio. Precio: <span className="font-semibold text-hc-warning">{PRECIO_DESTACADO}</span>.</p>
        {destacado && (
          <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            {textoDesde(fila.destacadoDesde) && (<><dt className="text-hc-n-600">Desde</dt><dd className="font-semibold">{textoDesde(fila.destacadoDesde)}</dd></>)}
            {textoOrden(fila, Number(fila.totalDestacados) || undefined) && (<><dt className="text-hc-n-600">Orden</dt><dd className="font-semibold">{textoOrden(fila, Number(fila.totalDestacados) || undefined)}</dd></>)}
          </dl>
        )}
        <button type="button" className={`${BOTON_AZUL} mt-3 w-full`} disabled={ocupado || (!puedeDestacar && !destacado)} onClick={() => setConfirmarDestacado(true)}>
          {destacado ? 'Quitar destacado' : 'Destacar negocio'}
        </button>
        <p className="mt-2 text-xs text-hc-n-600">Solo negocios Aprobados y con el catálogo visible.</p>
      </div>
      {confirmarDestacado && (
        <HojaConfirmacion
          {...confirmacionDestacado(texto(fila.nombreComercial, texto(fila.nombreEmpresa, 'el negocio')), !destacado)}
          ocupado={ocupado}
          onCancelar={cerrarConfirmacion}
          onConfirmar={() => void correr(
            () => adminService.setEmpresaDestacado(id, !destacado),
            () => { setConfirmarDestacado(false); onCambio() }, setError, setOcupado, 'No se pudo cambiar el destacado.',
          )}
        />
      )}
      <div className={TARJETA}>
        <h2 className={TITULO}>Ver el negocio</h2>
        <p className="mt-1 text-sm text-hc-n-600">Abre el panel de ese vendedor. Vos seguís siendo el administrador.</p>
        <button type="button" className={`${BOTON_PRIMARIO} mt-3`} disabled={ocupado} onClick={() => void verComo(id, plan, navigate, setError, setOcupado)}>
          Ver como el negocio
        </button>
      </div>
      <div className={TARJETA}>
        <h2 className={TITULO}>Estado de la tienda</h2>
        <label className="mt-2 block text-[13px] font-semibold text-hc-n-600">
          Motivo, si lo suspende
          <input value={motivo} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 ${CAMPO}`} />
        </label>
        <div className="mt-3 flex flex-wrap gap-2">
          <button
            type="button"
            className={BOTON_PRIMARIO}
            disabled={ocupado || !activable}
            title={activable ? undefined : 'La tienda ya está activa'}
            onClick={() => void pedirAprobacion(!pendiente)}
          >Activar</button>
          <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => void cambiarEstado('SUSPENDIDO')}>Suspender</button>
          <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => void cambiarEstado('INACTIVO')}>Inactivar</button>
        </div>
      </div>
      {aprobacion && (
        <HojaConfirmacion
          titulo={aprobacion.reactivar ? 'Reactivar negocio' : 'Aprobar negocio'}
          texto={aprobacion.texto}
          cta={aprobacion.reactivar ? 'Reactivar' : 'Aprobar'}
          ocupado={ocupado}
          onCancelar={cerrarAprobacion}
          onConfirmar={() => void correr(
            () => aprobacionService.aprobarEmpresa(id),
            () => { setAprobacion(null); onCambio() }, setError, setOcupado, 'No se pudo aprobar el negocio.',
          )}
        />
      )}
      {error && <p role="alert" className="rounded-[12px] bg-hc-danger-bg px-3 py-2 text-sm font-semibold text-hc-primary-text lg:col-span-2">{error}</p>}
    </div>
  )
}

async function vendidosDe(id: string): Promise<Record<string, unknown>> {
  try {
    const extra = await consolaService.ficha(id)
    return objetoDe(objetoDe(extra.data).vendidos)
  } catch (err) {
    console.error(err)
    return {}
  }
}

function Bloque({ id, bloque }: { id: string; bloque: string }) {
  const [filas, setFilas] = useState<Fila[]>([])
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  useEffect(() => {
    setEstado('carga')
    const carga = bloque === 'productos'
      ? adminService.getEmpresaTab(id, bloque).then(async (tab) => {
          const vendidos = await vendidosDe(id)
          setFilas(filasDe(tab.data).map((fila) => ({ ...fila, vendidos30: vendidos[texto(fila.id)] })))
        })
      : adminService.getEmpresaTab(id, bloque).then((r) => setFilas(filasDe(r.data)))
    carga
      .then(() => setEstado('listo'))
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [id, bloque])
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudo cargar este bloque.</Aviso>
  if (filas.length === 0) return <Aviso>Nada en este bloque.</Aviso>
  return (
    <ListaSalud>
      {filas.map((fila) => (
        <FilaSalud key={`${bloque}-${texto(fila.id, texto(fila.nombre, 'fila'))}`} nombre={tituloBloque(bloque, fila)} detalle={metaBloque(bloque, fila)} />
      ))}
    </ListaSalud>
  )
}

function Trabada({ id }: { id: string }) {
  const [motivos, setMotivos] = useState<string[]>([])
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  useEffect(() => {
    consolaService.ficha(id)
      .then((respuesta) => {
        const lista = objetoDe(respuesta.data).motivos
        setMotivos(Array.isArray(lista) ? lista.filter((item): item is string => typeof item === 'string') : [])
        setEstado('listo')
      })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [id])
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudo revisar por qué la tienda está trabada.</Aviso>
  if (motivos.length === 0) {
    return (
      <ListaSalud>
        <FilaSalud nombre="Nada la tiene trabada ahora" nivel="ok" estado="Al día" />
      </ListaSalud>
    )
  }
  return (
    <ListaSalud titulo="Por qué está trabada">
      {motivos.map((motivo) => <FilaSalud key={motivo} nombre={motivo} nivel="mal" estado="Revisar" />)}
    </ListaSalud>
  )
}

function Historia({ id }: { id: string }) {
  const [filas, setFilas] = useState<Fila[]>([])
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  useEffect(() => {
    auditoriaAdminService.listar({ empresaId: Number(id), page: 0, size: 20 })
      .then((respuesta) => { setFilas(filasDe(respuesta.data)); setEstado('listo') })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [id])
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudo cargar la historia.</Aviso>
  if (filas.length === 0) return <Aviso>Esta tienda todavía no tiene cambios anotados.</Aviso>
  return (
    <ListaSalud>
      {filas.map((fila) => (
        <FilaSalud
          key={texto(fila.id, texto(fila.fecha))}
          nombre={`${texto(fila.fecha, 'Sin hora')} · ${texto(fila.adminEmail, 'Operador')}`}
          detalle={texto(fila.detalle, texto(fila.accion, 'Cambio'))}
        />
      ))}
    </ListaSalud>
  )
}

function Membresia({ id }: { id: string }) {
  const [fila, setFila] = useState<Fila>({})
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  useEffect(() => {
    const numero = Number(id)
    if (!Number.isSafeInteger(numero)) {
      setEstado('error')
      return
    }
    adminBillingService.detalle(numero)
      .then((respuesta) => { setFila(objetoDe(objetoDe(respuesta.data).empresa)); setEstado('listo') })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [id])
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudo leer la membresía.</Aviso>
  return (
    <ListaSalud titulo={textoPlan(texto(fila.plan, 'Sin plan'))}>
      <FilaSalud nombre="Estado"><Valor>{texto(fila.estadoSuscripcion, texto(fila.estadoPlan, '—'))}</Valor></FilaSalud>
      <FilaSalud nombre="Vence"><Valor>{texto(fila.fechaVencPlan, 'sin fecha')}</Valor></FilaSalud>
      <FilaSalud nombre="Cobros fallidos"><Valor>{texto(fila.fallosCobro, '0')}</Valor></FilaSalud>
      <FilaSalud nombre="Mensualidad" detalle={`Comisión ${texto(fila.comisionPorcentaje, '—')}%`}><Valor>{colones(fila.precioMensual)}</Valor></FilaSalud>
      <FilaSalud
        nombre="Comisión efectiva"
        detalle={Number(fila.comisionExtraPct) > 0 ? `Incluye ${texto(fila.comisionExtraPct, '0')}% extra por no estar inscrito` : undefined}
      >
        <Valor>{`${texto(fila.comisionEfectivaPct, texto(fila.comisionPorcentaje, '—'))}%`}</Valor>
      </FilaSalud>
      <FilaSalud nombre="Situación fiscal"><Valor>{texto(fila.situacionFiscal, 'sin declarar')}</Valor></FilaSalud>
    </ListaSalud>
  )
}

function Valor({ children }: { children: string }) {
  return <span className="whitespace-nowrap text-sm font-semibold tabular-nums text-hc-n-900">{children}</span>
}

const NIVELES = [
  { id: 'LEVE', label: 'Leve', detalle: '7 días' },
  { id: 'MEDIANA', label: 'Mediana', detalle: '30 días' },
  { id: 'DEFINITIVA', label: 'Definitiva', detalle: 'Sin regreso' },
] as const

function Sancion({ id }: { id: string }) {
  const [nivel, setNivel] = useState('LEVE')
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [aviso, setAviso] = useState('')

  async function guardar() {
    setError('')
    setAviso('')
    try {
      const respuesta = await consolaService.sancionar(id, nivel, motivo, 'catalogo')
      const aplicada = objetoDe(respuesta.data)
      setAviso(`Quedó ${texto(aplicada.nivel, nivel)}. El catálogo se oculta y no entran altas nuevas.`)
      setMotivo('')
    } catch (err) {
      console.error(err)
      setError('Sin motivo no se guarda.')
    }
  }

  return (
    <section className={TARJETA}>
      <h2 className={TITULO}>Sanción</h2>
      <p className="mt-1 text-sm text-hc-n-600">Elegí el nivel. El motivo es lo único que se escribe.</p>
      <div className="mt-3 grid grid-cols-3 gap-2">
        {NIVELES.map((opcion) => (
          <button
            key={opcion.id}
            type="button"
            aria-pressed={nivel === opcion.id}
            onClick={() => setNivel(opcion.id)}
            className={`rounded-[12px] border px-2.5 py-2.5 text-left transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600 motion-reduce:transition-none ${
              nivel === opcion.id ? 'border-hc-blue-600 bg-hc-blue-50 text-hc-blue-600' : 'border-hc-n-200 hover:border-hc-n-400'
            }`}
          >
            <span className="block text-sm font-semibold">{opcion.label}</span>
            <span className="mt-0.5 block text-xs font-normal text-hc-n-600">{opcion.detalle}</span>
          </button>
        ))}
      </div>
      <label className="mt-3 block text-[13px] font-semibold text-hc-n-600">
        Motivo
        <textarea value={motivo} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 min-h-20 py-2 ${CAMPO}`} />
      </label>
      {error && <p className="mt-2 text-sm text-hc-primary-text">{error}</p>}
      {aviso && <p className="mt-2 text-sm font-semibold">{aviso}</p>}
      <button type="button" className={`${BOTON_PRIMARIO} mt-3`} onClick={() => void guardar()}>Guardar sanción</button>
    </section>
  )
}

function tituloBloque(bloque: string, fila: Fila): string {
  if (bloque === 'pedidos') return texto(fila.cliente, texto(fila.id, 'Pedido'))
  if (bloque === 'equipo') return texto(fila.nombre, 'Persona')
  return texto(fila.nombre, 'Producto')
}

function metaBloque(bloque: string, fila: Fila): string {
  if (bloque === 'pedidos') {
    const guia = texto(fila.numeroGuia)
    const origen = texto(fila.origen)
    return [
      texto(fila.fecha, ''),
      texto(fila.estado, '—'),
      origen,
      guia ? `guía ${guia}` : 'sin guía',
      colones(fila.total) === '—' ? '' : colones(fila.total),
    ].filter(Boolean).join(' · ')
  }
  if (bloque === 'equipo') return texto(fila.rol, '—')
  return `${texto(fila.categoria, 'Sin categoría')} · ${colones(fila.precio)} · stock ${texto(fila.stock, '0')}${texto(fila.vendidos30) ? ` · ${texto(fila.vendidos30)} vendidos en 30 días` : ''}`
}

async function correr(
  accion: () => Promise<unknown>,
  listo: () => void,
  fallar: (mensaje: string) => void,
  ocupado: (valor: boolean) => void,
  fallo: string,
) {
  ocupado(true)
  fallar('')
  try {
    await accion()
    listo()
  } catch (err) {
    console.error(err)
    fallar(fallo)
  } finally {
    ocupado(false)
  }
}

async function verComo(
  id: string,
  plan: string,
  navigate: (to: string) => void,
  fallar: (mensaje: string) => void,
  ocupado: (valor: boolean) => void,
) {
  ocupado(true)
  fallar('')
  try {
    const respuesta = await adminService.impersonarEmpresa(id)
    if (!esSesion(respuesta.data)) {
      fallar('No se pudo entrar como ese negocio.')
      return
    }
    useAuthStore.getState().impersonar(respuesta.data)
    navigate(prefijoPorPlan(plan))
  } catch (err) {
    console.error(err)
    fallar(mensajeDe(err, 'No se pudo entrar como ese negocio.'))
  } finally {
    ocupado(false)
  }
}

function mensajeDe(err: unknown, fallo: string): string {
  if (!err || typeof err !== 'object' || !('response' in err)) return fallo
  const data = (err as { response?: { data?: { message?: unknown } } }).response?.data
  return typeof data?.message === 'string' && data.message.trim() ? data.message : fallo
}

function esSesion(data: unknown): data is AuthResponse {
  return !!data && typeof data === 'object' && typeof (data as AuthResponse).accessToken === 'string'
}
