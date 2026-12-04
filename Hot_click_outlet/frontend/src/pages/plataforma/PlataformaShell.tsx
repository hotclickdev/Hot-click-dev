import { Suspense, useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { NavLink, useNavigate } from 'react-router-dom'
import { Helmet } from 'react-helmet-async'
import { HotClickMark } from '@/components/ui/BrandLogo'
import ThemeToggle from '@/components/ui/ThemeToggle'
import useAuthStore from '@/store/authStore'
import { moderacionService } from '@/services/moderacionService'
import { consolaService } from './consola'
import { IconoDominio } from './iconos'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'

type ItemMenu = { icono: string; label: string; to: string; exact?: boolean; badge?: 'moderacion' | 'dinero' | 'operacion' }

/* Riel agrupado por secciones, como el prototipo aprobado. Mismas rutas y etiquetas de antes. */
const GRUPOS: ReadonlyArray<{ titulo: string; items: ReadonlyArray<ItemMenu> }> = [
  {
    titulo: 'Operación',
    items: [
      { icono: 'inicio', label: 'Inicio', to: '/plataforma', exact: true },
      { icono: 'moderacion', label: 'Revisar', to: '/plataforma/moderacion', badge: 'moderacion' },
      { icono: 'pedidos', label: 'Pedidos', to: '/plataforma/pedidos' },
      { icono: 'campo', label: 'Campo', to: '/plataforma/operacion', badge: 'operacion' },
      { icono: 'ia', label: 'Bandeja', to: '/plataforma/bandeja' },
    ],
  },
  {
    titulo: 'Negocios',
    items: [
      { icono: 'negocios', label: 'Tiendas', to: '/plataforma/negocios' },
      { icono: 'crm', label: 'CRM', to: '/plataforma/crm' },
    ],
  },
  {
    titulo: 'Dinero',
    items: [
      { icono: 'dinero', label: 'Quincena', to: '/plataforma/dinero', badge: 'dinero' },
      { icono: 'facturas', label: 'Facturas de negocios', to: '/plataforma/facturas-negocios' },
    ],
  },
  {
    titulo: 'Fiscal',
    items: [
      { icono: 'contador', label: 'Contador IA', to: '/plataforma/contador' },
      { icono: 'reglas', label: 'Reglas', to: '/plataforma/reglas' },
    ],
  },
  {
    titulo: 'Ajustes',
    items: [
      { icono: 'control', label: 'Control', to: '/plataforma/control' },
      { icono: 'seguridad', label: 'Acceso', to: '/plataforma/seguridad' },
      { icono: 'ia', label: 'IA', to: '/plataforma/ia' },
      { icono: 'ia', label: 'Bot', to: '/plataforma/bot' },
    ],
  },
]

const TODOS = GRUPOS.flatMap((grupo) => grupo.items)
const FOCO = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600'

/** Cascarón de la consola: riel oscuro por secciones, barra con búsqueda y la cuenta arriba a la derecha. */
export default function PlataformaShell({ children }: { children: ReactNode }) {
  const navigate = useNavigate()
  const [consulta, setConsulta] = useState('')
  const [cuentas, setCuentas] = useState<Record<string, number>>({})

  useEffect(() => {
    moderacionService.resumen()
      .then((resumen) => {
        setCuentas({
          moderacion: resumen.empresas + resumen.ofertas + resumen.testimonios + resumen.cuentasCobro + resumen.reportesProducto,
          dinero: resumen.sinpe + resumen.payouts,
          operacion: resumen.recolecciones,
        })
      })
      .catch((err: unknown) => console.error(err))
  }, [])

  async function buscar(event: FormEvent) {
    event.preventDefault()
    const q = consulta.trim()
    if (!q) {
      navigate('/plataforma/negocios')
      return
    }
    try {
      const respuesta = await consolaService.buscar(q)
      const data = respuesta.data
      if (data && typeof data === 'object' && !Array.isArray(data)) {
        const fila = data as { tipo?: string; id?: number }
        if (fila.tipo === 'pedido' && fila.id) {
          navigate(`/plataforma/pedidos/${fila.id}`)
          return
        }
        if (fila.tipo === 'tienda' && fila.id) {
          navigate(`/plataforma/negocios/${fila.id}`)
          return
        }
        if (fila.tipo === 'comprador' && fila.id) {
          navigate(`/plataforma/compradores/${fila.id}`)
          return
        }
      }
    } catch (err) {
      console.error(err)
    }
    navigate(`/plataforma/negocios?q=${encodeURIComponent(q)}`)
  }

  return (
    <div className="hc-consola min-h-dvh bg-hc-n-50 font-sans text-hc-n-900">
      <Helmet><meta name="robots" content="noindex, nofollow" /></Helmet>
      <div className="flex min-h-dvh">
        {/* QA-131-2: el riel acompaña todo el alto de la página; el menú queda fijo arriba. */}
        <div className="hidden w-[232px] shrink-0 bg-(--hc-rail) md:block" data-testid="barra-admin">
          <nav aria-label="Dominios de HotClick" className="sticky top-0 flex h-dvh flex-col px-2.5 py-4 text-(--hc-rail-fg)">
            <div className="flex items-center gap-2.5 px-2 pb-2.5">
              <span className="grid size-8 place-items-center rounded-[10px] bg-white">
                <HotClickMark size={20} />
              </span>
              <span className="font-display text-[15px] font-extrabold leading-5 text-white">HotClick ADMIN</span>
            </div>
            <div className="-mx-2.5 flex flex-1 flex-col overflow-y-auto px-2.5 pb-2">
              {GRUPOS.map((grupo) => (
                <div key={grupo.titulo} role="group" aria-labelledby={`grupo-${grupo.titulo}`} className="flex flex-col gap-0.5">
                  <p id={`grupo-${grupo.titulo}`} className="px-2.5 pb-1 pt-3 text-[11px] font-semibold uppercase tracking-[.06em] text-(--hc-rail-muted)">
                    {grupo.titulo}
                  </p>
                  {grupo.items.map((item) => (
                    <ItemRiel key={item.to} item={item} cuenta={item.badge ? cuentas[item.badge] : undefined} />
                  ))}
                </div>
              ))}
            </div>
          </nav>
        </div>
        <div className="flex min-w-0 flex-1 flex-col">
          <header className="sticky top-0 z-20 flex h-16 items-center gap-2 border-b border-hc-n-200 bg-hc-surface px-4 sm:gap-3">
            <span className="grid size-8 shrink-0 place-items-center rounded-[10px] bg-white md:hidden"><HotClickMark size={20} /></span>
            <form onSubmit={buscar} role="search" className="min-w-0 flex-1">
              <label className="sr-only" htmlFor="buscar-negocio">Buscar tienda</label>
              <div className="relative max-w-xl">
                <svg aria-hidden="true" viewBox="0 0 24 24" className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-hc-n-600" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round">
                  <circle cx="11" cy="11" r="6.5" />
                  <path d="m16 16 4 4" />
                </svg>
                <input
                  id="buscar-negocio"
                  value={consulta}
                  onChange={(e) => setConsulta(e.target.value)}
                  placeholder="Buscar tienda, pedido, comprador o cédula"
                  className="h-11 w-full rounded-[12px] border border-hc-n-200 bg-hc-n-50 pl-9 pr-3 text-sm text-hc-n-900 outline-none placeholder:text-hc-n-500 focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--color-hc-blue-100)]"
                />
              </div>
            </form>
            <ThemeToggle className={`grid size-11 shrink-0 place-items-center ${FOCO}`} />
            <CuentaUsuario />
          </header>
          <nav aria-label="Dominios, vista compacta" className="flex gap-1 overflow-x-auto border-b border-hc-n-200 bg-hc-surface px-3 py-2 md:hidden">
            {TODOS.map((item) => (
              <ItemCompacto key={`m-${item.to}`} item={item} cuenta={item.badge ? cuentas[item.badge] : undefined} />
            ))}
          </nav>
          <main className="flex-1 px-4 py-4 md:px-6 md:py-5">
            {/* Cada pantalla es lazy: el Suspense va aquí para que el menú y la cabecera no parpadeen al navegar. */}
            <div className="mx-auto w-full max-w-[1280px]">
              <Suspense fallback={<CargandoPantalla />}>{children}</Suspense>
            </div>
          </main>
        </div>
      </div>
    </div>
  )
}

function CargandoPantalla() {
  return (
    <div role="status" aria-live="polite" className="grid gap-3" data-testid="cargando-pantalla">
      <span className="sr-only">Cargando…</span>
      <div className="h-8 w-48 animate-pulse rounded-lg bg-hc-n-200 motion-reduce:animate-none" />
      <div className="h-32 animate-pulse rounded-[14px] bg-hc-n-200 motion-reduce:animate-none" />
      <div className="h-32 animate-pulse rounded-[14px] bg-hc-n-200 motion-reduce:animate-none" />
    </div>
  )
}

function Insignia({ cuenta, compacta = false }: { cuenta?: number; compacta?: boolean }) {
  if (cuenta == null || cuenta <= 0) return null
  return (
    <span className={`ml-auto rounded-full px-[7px] text-[11px] font-bold leading-[18px] ${compacta ? 'bg-hc-blue-600 text-hc-n-0' : 'bg-hc-primary-boton text-white'}`}>
      {cuenta}
    </span>
  )
}

function ItemRiel({ item, cuenta }: { item: ItemMenu; cuenta?: number }) {
  return (
    <NavLink
      to={item.to}
      end={item.exact}
      className={({ isActive }) => `relative flex min-h-10 items-center gap-2.5 rounded-[10px] px-2.5 text-sm font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-(--hc-rail-fg) ${
        isActive
          ? 'bg-(--hc-rail-activo) text-white before:absolute before:-left-2.5 before:bottom-2 before:top-2 before:w-[3px] before:rounded-r-[3px] before:bg-hc-primary'
          : 'hover:bg-(--hc-rail-hover) hover:text-white'
      }`}
    >
      <IconoDominio id={item.icono} className="size-[18px] shrink-0" />
      <span className="flex-1 truncate">{item.label}</span>
      <Insignia cuenta={cuenta} />
    </NavLink>
  )
}

function ItemCompacto({ item, cuenta }: { item: ItemMenu; cuenta?: number }) {
  return (
    <NavLink
      to={item.to}
      end={item.exact}
      className={({ isActive }) => `flex min-h-10 shrink-0 items-center gap-2 rounded-[10px] px-3 text-sm font-semibold ${FOCO} ${
        isActive ? 'bg-hc-blue-50 text-hc-blue-600' : 'text-hc-n-600'
      }`}
    >
      <IconoDominio id={item.icono} className="size-4 shrink-0" />
      <span className="whitespace-nowrap">{item.label}</span>
      <Insignia cuenta={cuenta} compacta />
    </NavLink>
  )
}

function CuentaUsuario() {
  const navigate = useNavigate()
  const nombre = useAuthStore((s) => s.userName)
  const correo = useAuthStore((s) => s.userEmail)
  const cerrarSesionCompleta = useCerrarSesion()
  const [abierta, setAbierta] = useState(false)
  const visible = nombre?.trim() || correo || 'Administrador'
  const inicial = visible.slice(0, 1).toUpperCase()
  const contenedor = useRef<HTMLDivElement>(null)
  const boton = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)

  /* Patrón menú: al abrir el foco entra al primer ítem; flechas, Inicio y Fin se mueven
     entre ítems; Esc cierra y devuelve el foco al botón; Tab o un clic afuera lo cierran. */
  useEffect(() => {
    if (!abierta) return
    const items = () => Array.from(menu.current?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? [])
    items()[0]?.focus()
    function tecla(evento: KeyboardEvent) {
      const lista = items()
      const actual = lista.indexOf(document.activeElement as HTMLElement)
      if (evento.key === 'Escape') {
        evento.preventDefault()
        setAbierta(false)
        boton.current?.focus()
      } else if (evento.key === 'ArrowDown' || evento.key === 'ArrowUp') {
        evento.preventDefault()
        const paso = evento.key === 'ArrowDown' ? 1 : -1
        lista[(actual + paso + lista.length) % lista.length]?.focus()
      } else if (evento.key === 'Home' || evento.key === 'End') {
        evento.preventDefault()
        lista[evento.key === 'Home' ? 0 : lista.length - 1]?.focus()
      } else if (evento.key === 'Tab') {
        setAbierta(false)
      }
    }
    function clicAfuera(evento: PointerEvent) {
      if (contenedor.current && !contenedor.current.contains(evento.target as Node)) setAbierta(false)
    }
    document.addEventListener('keydown', tecla)
    document.addEventListener('pointerdown', clicAfuera)
    return () => {
      document.removeEventListener('keydown', tecla)
      document.removeEventListener('pointerdown', clicAfuera)
    }
  }, [abierta])

  return (
    <div ref={contenedor} className="relative shrink-0">
      <button
        ref={boton}
        type="button"
        aria-expanded={abierta}
        aria-haspopup="menu"
        aria-label={`Cuenta de ${visible}`}
        onClick={() => setAbierta((v) => !v)}
        className={`flex h-11 items-center gap-2 rounded-[12px] px-1 text-hc-n-900 hover:bg-hc-n-100 sm:pr-3 ${FOCO}`}
      >
        <span aria-hidden="true" className="grid size-8 place-items-center rounded-full bg-hc-blue-100 font-display text-sm font-bold text-hc-blue-600">{inicial}</span>
        <span className="hidden text-left sm:block">
          <span className="block max-w-36 truncate text-sm font-semibold leading-4">{visible}</span>
          <span className="block text-[11px] font-medium text-hc-n-600">Administrador</span>
        </span>
      </button>
      {abierta && (
        <div ref={menu} role="menu" aria-label="Cuenta" className="absolute right-0 top-12 z-30 grid w-64 gap-2 rounded-[14px] border border-hc-n-200 bg-hc-surface p-3 shadow-[0_12px_40px_rgba(0,0,0,.18)]">
          <div>
            <p className="font-display text-base font-bold">{visible}</p>
            <p className="truncate text-xs text-hc-n-600">{correo}</p>
          </div>
          <p className="rounded-[10px] bg-hc-blue-50 px-2.5 py-1.5 text-xs font-semibold text-hc-blue-600">Vos sos el administrador, no un vendedor.</p>
          <button type="button" role="menuitem" tabIndex={-1} className={`min-h-10 w-full rounded-[12px] border border-hc-n-200 bg-hc-surface text-sm font-semibold hover:border-hc-n-400 ${FOCO}`} onClick={() => { setAbierta(false); navigate('/plataforma/cuenta') }}>
            Ver la cuenta
          </button>
          <button type="button" role="menuitem" tabIndex={-1} className={`min-h-10 w-full rounded-[12px] bg-hc-primary-boton text-sm font-semibold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press ${FOCO}`} onClick={cerrarSesionCompleta}>
            Salir
          </button>
        </div>
      )}
    </div>
  )
}
