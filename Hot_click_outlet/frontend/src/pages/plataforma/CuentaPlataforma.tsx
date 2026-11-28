import { Link } from 'react-router-dom'
import useAuthStore from '@/store/authStore'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { BOTON_AZUL, BOTON_PRIMARIO, Chip, Encabezado, FilaSalud, ListaSalud, TARJETA, TITULO } from './piezas'

export default function CuentaPlataforma() {
  const nombre = useAuthStore((s) => s.userName)
  const correo = useAuthStore((s) => s.userEmail)
  const cerrarSesionCompleta = useCerrarSesion()
  const visible = nombre?.trim() || 'Administrador'

  return (
    <div className="flex flex-col gap-3.5">
      <Encabezado titulo="Cuenta" detalle="Tu acceso a la consola de HotClick." />
      <div className="grid grid-cols-[minmax(0,1fr)] items-start gap-3.5 xl:grid-cols-[minmax(0,1fr)_minmax(280px,0.6fr)]">
        <section className={`${TARJETA} flex flex-col gap-3`}>
          <div className="flex flex-wrap items-center gap-3">
            <span aria-hidden="true" className="grid size-12 shrink-0 place-items-center rounded-full bg-hc-blue-100 font-display text-lg font-bold text-hc-blue-600">
              {visible.slice(0, 1).toUpperCase()}
            </span>
            <div className="min-w-0">
              <p className="truncate font-display text-lg font-bold text-hc-n-900">{visible}</p>
              <p className="truncate text-sm text-hc-n-600">{correo}</p>
            </div>
            <span className="ml-auto"><Chip tono="azul">Administrador</Chip></span>
          </div>
          <p className="rounded-[10px] bg-hc-blue-50 px-2.5 py-1.5 text-sm font-semibold text-hc-blue-600">Vos sos el administrador de HotClick, no el usuario de una tienda.</p>
          <ListaSalud>
            <FilaSalud nombre="Rol" detalle="Consola de plataforma"><Chip tono="azul">ADMIN</Chip></FilaSalud>
            <FilaSalud nombre="Correo" detalle={<span className="break-all">{correo ?? '—'}</span>} />
          </ListaSalud>
        </section>
        <div className="flex flex-col gap-3.5">
          <section className={TARJETA}>
            <h2 className={TITULO}>Verificación en dos pasos</h2>
            <p className="mt-1 text-sm text-hc-n-600">Activá el código o la llave de seguridad para que nadie entre a la consola solo con tu contraseña.</p>
            <Link to="/perfil?vista=seguridad" className={`${BOTON_AZUL} mt-3 w-full`}>
              Configurar la verificación
            </Link>
          </section>
          <section className={TARJETA}>
            <h2 className={TITULO}>Sesión</h2>
            <p className="mt-1 text-sm text-hc-n-600">Al salir vuelve al ingreso. Las tiendas siguen en su propia sesión.</p>
            <button type="button" className={`${BOTON_PRIMARIO} mt-3 w-full`} onClick={cerrarSesionCompleta}>
              Salir
            </button>
          </section>
        </div>
      </div>
    </div>
  )
}
