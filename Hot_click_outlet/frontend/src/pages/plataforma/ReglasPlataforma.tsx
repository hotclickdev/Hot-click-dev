import { useEffect, useState } from 'react'
import { billingService } from '@/services/billingService'
import { adminService } from '@/services/orderService'
import { flagService } from '@/services/flagService'
import { filasDe, texto, type Fila } from './normalizar'
import { Aviso, Carga, Chip, Encabezado, FilaSalud, ListaSalud, Segmento, TARJETA } from './piezas'
import { textoPlan } from './textos'
import { formatPrice } from '@/utils/format'
import useAuthStore from '@/store/authStore'
import EnviosReglas from './EnviosReglas'
import FiscalReglas from './FiscalReglas'

type CargaEstado = 'carga' | 'listo' | 'error'

export default function ReglasPlataforma() {
  type Vista = 'planes' | 'accesos' | 'tecnico' | 'envios' | 'fiscal'
  const [vista, setVista] = useState<Vista>('planes')
  // A-2: los montos de envío los edita solo ADMIN (el backend también lo exige).
  const esAdmin = useAuthStore((s) => s.userRole) === 'ADMIN'
  return (
    <div className="flex flex-col gap-3.5">
      <Encabezado titulo="Reglas" detalle="Planes, operadores, interruptores, envíos y reglas fiscales." />
      <Segmento
        opciones={[
          { id: 'planes', label: 'Planes' }, { id: 'accesos', label: 'Accesos' }, { id: 'tecnico', label: 'Técnico' },
          ...(esAdmin ? [{ id: 'envios', label: 'Envíos' }, { id: 'fiscal', label: 'Fiscal' }] : []),
        ]}
        valor={vista}
        onChange={(id) => setVista(id as Vista)}
        etiqueta="Secciones de reglas"
      />
      {vista === 'planes' && <Planes />}
      {vista === 'accesos' && <Accesos />}
      {vista === 'tecnico' && <Tecnico />}
      {vista === 'envios' && esAdmin && <EnviosReglas />}
      {vista === 'fiscal' && esAdmin && <FiscalReglas />}
      <p className="rounded-[10px] bg-hc-blue-50 px-2.5 py-1.5 text-xs text-hc-blue-600">La comisión del plan se lee aquí. Dinero no la edita.</p>
    </div>
  )
}

function Planes() {
  const { filas, estado } = useLista(billingService.getPlanes)
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudieron cargar los planes.</Aviso>
  return (
    <div className="flex flex-col gap-3">
      <div className="flex items-center justify-between gap-3">
        <h2 className="font-display text-xl font-bold text-hc-n-900">Planes publicados</h2>
        <Chip tono="azul">{`${filas.length} planes`}</Chip>
      </div>
      <ul className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,200px),1fr))] gap-2.5">
        {filas.map((fila) => (
          <li key={texto(fila.nombre, texto(fila.id, 'plan'))} className={`${TARJETA} grid gap-1`}>
            <p className="text-sm font-semibold text-hc-n-600">{textoPlan(texto(fila.nombre, 'Plan'))}</p>
            <p className="font-display text-[30px] font-extrabold leading-9 tabular-nums text-hc-n-900">{porcentaje(fila.comisionPorcentaje ?? fila.comision)}</p>
            <p className="text-xs text-hc-n-500">Comisión · mensualidad {plata(fila.precioMensual ?? fila.precio)}</p>
          </li>
        ))}
      </ul>
    </div>
  )
}

function Accesos() {
  const { filas, estado } = useLista(adminService.getOperadores)
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudieron cargar los accesos.</Aviso>
  if (filas.length === 0) return <Aviso>No hay operadores de plataforma.</Aviso>
  return (
    <ListaSalud titulo="Operadores de plataforma">
      {filas.map((fila) => {
        const nombre = texto(fila.nombre, 'Operador')
        return (
          <FilaSalud
            key={texto(fila.id, texto(fila.correo, 'user'))}
            nombre={(
              <span className="flex items-center gap-2.5">
                <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-hc-blue-100 font-display text-sm font-bold text-hc-blue-600">
                  {nombre.trim().slice(0, 1).toUpperCase()}
                </span>
                <span className="min-w-0">
                  <span className="block truncate">{nombre}</span>
                  <span className="block truncate text-sm font-normal text-hc-n-500">{texto(fila.correo, '')}</span>
                </span>
              </span>
            )}
          >
            <Chip tono="azul">{texto(fila.rol, 'ADMIN')}</Chip>
          </FilaSalud>
        )
      })}
    </ListaSalud>
  )
}

function Tecnico() {
  const { filas, estado } = useLista(flagService.list)
  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudieron cargar los interruptores.</Aviso>
  if (filas.length === 0) return <Aviso>No hay interruptores en la lista.</Aviso>
  return (
    <ListaSalud titulo="Interruptores técnicos">
      {filas.map((fila) => {
        const activo = fila.activo === true || fila.on === true
        return (
          <FilaSalud
            key={texto(fila.nombre, texto(fila.flag, texto(fila.id, 'flag')))}
            nombre={<span className="break-all">{texto(fila.nombre, texto(fila.flag, 'Interruptor'))}</span>}
            nivel={activo ? 'ok' : 'apagado'}
            estado={activo ? 'Encendido' : 'Apagado'}
          />
        )
      })}
    </ListaSalud>
  )
}

function porcentaje(valor: unknown): string {
  const crudo = texto(valor, '')
  if (!crudo) return '—'
  return crudo.includes('%') ? crudo : `${crudo}%`
}

function plata(valor: unknown): string {
  const n = typeof valor === 'number' ? valor : Number(texto(valor, ''))
  if (!texto(valor, '') || !Number.isFinite(n)) return '—'
  return formatPrice(n)
}

function useLista(cargar: () => Promise<{ data: unknown }>) {
  const [filas, setFilas] = useState<Fila[]>([])
  const [estado, setEstado] = useState<CargaEstado>('carga')
  useEffect(() => {
    cargar()
      .then((r) => { setFilas(filasDe(r.data)); setEstado('listo') })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [cargar])
  return { filas, estado }
}
