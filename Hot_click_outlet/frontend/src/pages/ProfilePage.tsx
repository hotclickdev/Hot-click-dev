import { useState, useEffect, useCallback, useMemo, useRef, type ReactNode } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import MainLayout from '@/layouts/MainLayout'
import useAuthStore from '@/store/authStore'
import { cerrarSesionCompleta, cerrarSesionEnTodos } from '@/services/cerrarSesion'
import { guardarAvisoTodas } from '@/utils/avisoSesionCerrada'
import useWishlistStore from '@/store/wishlistStore'
import { useToast } from '@/components/ui/Toast'
import { adminService } from '@/services/orderService'
import { authService } from '@/services/authService'
import { servicioService } from '@/services/servicioService'
import { testimonioService } from '@/services/testimonioService'
import { garantiaService } from '@/services/garantiaService'
import { QUERY_MIS_GARANTIAS, listaGarantias } from './solicitudes/garantiasHelpers'
import AdminWebAuthnSetup from '@/components/admin/AdminWebAuthnSetup'
import { useEsDesktop } from '@/hooks/useEsDesktop'
import EmpresaCard from './perfil/EmpresaCard'
import AbrirNegocioCard from './perfil/AbrirNegocioCard'
import AdministrarCuentaCard from './perfil/AdministrarCuentaCard'
import ElevarAdminModal from './perfil/ElevarAdminModal'
import { irAAdministrar } from './perfil/administrarCuenta'
import { tieneAppActiva } from './perfil/elevarAdmin'
import { muestraAbrirNegocio, rutaAbrirNegocio } from './perfil/abrirNegocio'
import ProfileDatosCard from './perfil/ProfileDatosCard'
import ChangePasswordModal from './perfil/ChangePasswordModal'
import TwoFAModal from './perfil/TwoFAModal'
import CuentaResumen from './perfil/cuenta/CuentaResumen'
import CuentaOpiniones from './perfil/cuenta/CuentaOpiniones'
import CuentaSeguridad from './perfil/cuenta/CuentaSeguridad'
import MenuLateralCuenta, { type SeccionCuenta } from './perfil/cuenta/MenuLateralCuenta'
import { construirEventos, pedidoEnCurso, puedeCambiar2FA, type OpinionEnviada, type ProductoPorOpinar } from './perfil/cuenta/cuentaHelpers'
import { flagCampoApi } from './perfil/perfilHelpers'
import { cargarHistorialComprador } from './pedidos/historialComprador'
import type { SolicitudBusqueda } from './servicios/serviciosHelpers'
import type { PedidoCliente } from './pedidos/pedidoHelpers'

type Vista = 'resumen' | 'opiniones' | 'seguridad'

/** El interceptor de `api` ya desenvuelve `{ success, data }`: la lista llega directa; se acepta también el sobre. */
function extraerLista<T>(data: unknown): T[] {
  if (Array.isArray(data)) return data as T[]
  if (data && typeof data === 'object' && 'data' in data) {
    const inner = (data as { data: unknown }).data
    if (Array.isArray(inner)) return inner as T[]
  }
  return []
}

function textoDe(data: unknown, campo: string): string | null {
  if (!data || typeof data !== 'object') return null
  const raiz = 'data' in data ? (data as { data: unknown }).data : data
  if (!raiz || typeof raiz !== 'object') return null
  const valor = (raiz as Record<string, unknown>)[campo]
  return typeof valor === 'string' && valor.trim() ? valor : null
}

/** `/perfil` (Mi cuenta): resumen, y por `?vista=` las subpantallas de Figma sin tocar `AppRoutes`. */
function vistaDesdeUrl(busqueda: URLSearchParams, hash: string): Vista {
  const vista = busqueda.get('vista')
  if (vista === 'opiniones' || hash === '#opinion') return 'opiniones'
  if (vista === 'seguridad' || hash === '#seguridad') return 'seguridad'
  return 'resumen'
}

export default function ProfilePage() {
  const navigate = useNavigate()
  const toast = useToast()
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const { hash } = useLocation()
  const [busqueda] = useSearchParams()
  const vista = vistaDesdeUrl(busqueda, hash)
  const esDesktop = useEsDesktop()

  const userId = useAuthStore((s) => s.userId)
  const userName = useAuthStore((s) => s.userName)
  const userEmail = useAuthStore((s) => s.userEmail)
  const userRole = useAuthStore((s) => s.userRole)
  const empresaNombre = useAuthStore((s) => s.empresaNombre)
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const empresaId = useAuthStore((s) => s.empresaId)
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const cuentaElevada = useAuthStore((s) => s.cuentaElevada)
  const logout = useAuthStore((s) => s.logout)
  const login = useAuthStore((s) => s.login)
  const isAdmin = useAuthStore((s) => s.isAdmin)
  const favoritos = useWishlistStore((s) => s.items.length)

  const [orders, setOrders] = useState<PedidoCliente[]>([])
  const [twoFAEnabled, setTwoFAEnabled] = useState(false)
  // Solo la app (TOTP): con el código por correo activo, el modal tiene que ofrecer agregarla, no «desactivar».
  const [appActiva, setAppActiva] = useState(false)
  const [show2FASetup, setShow2FASetup] = useState(false)
  const [showChangePassword, setShowChangePassword] = useState(false)
  const [showElevarAdmin, setShowElevarAdmin] = useState(false)

  useEffect(() => {
    if (!userId) return
    // Todo el historial, no solo la primera página: el resumen cuenta pedidos y «en camino» (QA H-65).
    cargarHistorialComprador(userId)
      .then(setOrders)
      .catch(() => toast({ message: t('cuenta.errorPedidos'), type: 'error' }))
  }, [userId]) // eslint-disable-line react-hooks/exhaustive-deps -- montaje por userId

  const cargar2FA = useCallback(() => {
    authService.get2FAStatus()
      .then(({ data }) => {
        const activo = flagCampoApi(data, 'enabled') ?? false
        setTwoFAEnabled(activo)
        setAppActiva(tieneAppActiva(data))
      })
      .catch(() => toast({ message: t('cuenta.error2FA'), type: 'error' }))
  }, [toast, t])

  useEffect(() => {
    // Sesión de comprador de una cuenta elevada: el servidor no deja tocar el 2FA desde acá.
    if (cuentaElevada) return
    cargar2FA()
  }, []) // eslint-disable-line react-hooks/exhaustive-deps -- montaje único

  // Mismos datos que ya cargan Servicios HOT y las opiniones: sin endpoint nuevo.
  const { data: solicitudes = [] } = useQuery({
    queryKey: ['mis-solicitudes-servicio'],
    queryFn: () => servicioService.misSolicitudes().then((r) => extraerLista<SolicitudBusqueda>(r.data)),
    enabled: !!userId,
  })
  const { data: garantias = [] } = useQuery({
    queryKey: QUERY_MIS_GARANTIAS,
    queryFn: () => garantiaService.misSolicitudes().then((r) => listaGarantias(r.data)),
    enabled: !!userId,
  })
  const { data: porOpinar = [] } = useQuery({
    queryKey: ['productos-para-resenar'],
    queryFn: () => testimonioService.getProductosParaResenar().then((r) => extraerLista<ProductoPorOpinar>(r.data)),
    enabled: !!userId,
  })
  const { data: opiniones = [] } = useQuery({
    queryKey: ['mis-testimonios'],
    queryFn: () => testimonioService.getMisTestimonios().then((r) => extraerLista<OpinionEnviada>(r.data)),
    enabled: !!userId && vista === 'opiniones',
  })
  const { data: telefono = null } = useQuery({
    queryKey: ['usuario-telefono', userId],
    queryFn: () => adminService.getUsuario(userId as number).then((r) => textoDe(r.data, 'telefono')),
    enabled: !!userId && vista === 'seguridad',
  })

  // La sesión se limpia al salir de /perfil: si se limpiara antes, la ruta protegida redirigiría a /login con retorno a /perfil.
  const cerrandoSesion = useRef(false)
  useEffect(() => () => { if (cerrandoSesion.current) logout() }, [logout])

  const handleLogout = () => {
    // Revoca con el Bearer capturado y espera; el logout local corre al desmontar (cerrandoSesion), tras navegar.
    void cerrarSesionCompleta({
      token: useAuthStore.getState().token,
      cerrarLocal: () => { cerrandoSesion.current = true },
      avisar: () => toast({ message: t('profile.loggedOut'), type: 'info' }),
      navegar: (d) => navigate(d, { replace: true }),
      destino: '/',
    })
  }

  // google-cuenta-elevada: cierra la sesión de comprador y lleva a /login con el correo listo para la contraseña.
  const entrarAAdministrar = () => {
    void irAAdministrar({
      token: useAuthStore.getState().token,
      correo: userEmail,
      cerrarLocal: () => { cerrandoSesion.current = true },
      avisar: () => toast({ message: t('cuentaElevadaGoogle.aviso'), type: 'info' }),
      navegar: (destino, estado) => navigate(destino, { replace: true, state: estado }),
    })
  }

  const enCurso = useMemo(() => pedidoEnCurso(orders), [orders])
  const eventos = useMemo(() => construirEventos(orders, solicitudes, porOpinar), [orders, solicitudes, porOpinar])
  const alEnviarOpinion = () => {
    void queryClient.invalidateQueries({ queryKey: ['mis-testimonios'] })
    void queryClient.invalidateQueries({ queryKey: ['productos-para-resenar'] })
  }

  const cerrarCuenta = () => {
    void cerrarSesionCompleta({
      token: useAuthStore.getState().token,
      cerrarLocal: logout,
      avisar: () => toast({ message: t('profile.arcoCloseOk'), type: 'info' }),
      navegar: (d) => navigate(d),
      destino: '/',
    })
  }

  const cuentaNegocio = { userRole, empresaId, rolEquipo }
  // El panel lo mandó acá por la verificación en dos pasos: la tarjeta que lo explica va primero.
  const exigeDosPasos = cuentaElevada === 'ADMIN' && busqueda.get('admin2fa') === '1'
  let extraResumen: ReactNode = null
  if (cuentaElevada) {
    extraResumen = <div className="px-4 pb-5 lg:px-0"><AdministrarCuentaCard cuenta={cuentaElevada} onAdministrar={entrarAAdministrar} onElevar={() => setShowElevarAdmin(true)} exigeDosPasos={exigeDosPasos} /></div>
  } else if (userRole === 'EMPRENDEDOR' && empresaNombre) {
    extraResumen = <div className="px-4 pb-5 lg:px-0"><EmpresaCard empresaNombre={empresaNombre} empresaSlug={empresaSlug} /></div>
  } else if (muestraAbrirNegocio(cuentaNegocio)) {
    extraResumen = <div className="px-4 pb-5 lg:px-0"><AbrirNegocioCard ruta={rutaAbrirNegocio(cuentaNegocio)} /></div>
  }

  const tarjetaArco = vista === 'resumen'
    ? <ProfileDatosCard onCerrada={cerrarCuenta} />
    : null

  const contenido = vista === 'opiniones'
    ? <CuentaOpiniones porOpinar={porOpinar} pedidos={orders} opiniones={opiniones} onEnviada={alEnviarOpinion} foco={{ pedidoId: busqueda.get('pedido'), productoId: busqueda.get('producto') }} />
    : vista === 'seguridad'
      ? (
        <CuentaSeguridad
          nombre={userName}
          correo={userEmail}
          telefono={telefono}
          twoFAActiva={twoFAEnabled}
          puedeCambiar2FA={puedeCambiar2FA(userRole)}
          onCambiarContrasena={() => setShowChangePassword(true)}
          onCambiar2FA={() => setShow2FASetup(true)}
          onCerrarSesion={handleLogout}
          onCerrarTodas={() => cerrarSesionEnTodos({
            token: useAuthStore.getState().token,
            guardarAviso: () => guardarAvisoTodas(),
            cerrarLocal: logout,
            navegar: (d) => navigate(d, { replace: true }),
          })}
          onErrorCerrarTodas={() => toast({ message: t('cerrarTodasSesiones.error'), type: 'error' })}
          extra={userRole === 'ADMIN' ? <AdminWebAuthnSetup /> : null}
        />
      )
      : (
        <CuentaResumen
          nombre={userName}
          correo={userEmail}
          esDesktop={esDesktop}
          pedidos={orders}
          pedidoEnCurso={enCurso}
          solicitudes={solicitudes}
          garantias={garantias.length}
          porOpinar={porOpinar}
          favoritos={favoritos}
          twoFAActiva={twoFAEnabled}
          eventos={eventos}
        />
      )

  const titulo = vista === 'opiniones' ? t('cuenta.menu.opiniones') : vista === 'seguridad' ? t('cuenta.menu.seguridad') : t('cuenta.menu.resumen')
  const seccion: SeccionCuenta = vista
  const modales = (
    <>
      <ChangePasswordModal open={showChangePassword} onClose={() => setShowChangePassword(false)} refreshToken={null} figma={userRole === 'USUARIO_FINAL'} />
      {cuentaElevada === 'ADMIN' && (
        <ElevarAdminModal
          open={showElevarAdmin}
          onClose={() => setShowElevarAdmin(false)}
          figma={userRole === 'USUARIO_FINAL'}
          onVolverEntrar={() => { setShowElevarAdmin(false); logout(); navigate('/login', { replace: true }) }}
          onSesion={(auth, destino) => { cerrandoSesion.current = false; login(auth); navigate(destino, { replace: true }) }}
        />
      )}
      {isAdmin() && (
        <TwoFAModal open={show2FASetup} onClose={() => setShow2FASetup(false)} enabled={appActiva} onToggle={cargar2FA} figma={userRole === 'USUARIO_FINAL'} />
      )}
    </>
  )

  if (esDesktop) {
    return (
      <MainLayout encabezadoEscritorio="compacto">
        <div className="mx-auto flex w-[calc(100%-4rem)] max-w-[1200px] items-start gap-10 pb-10 pt-8">
          <MenuLateralCuenta activa={seccion} nombre={userName} correo={userEmail} onCerrarSesion={handleLogout} />
          <div className="flex min-w-0 flex-1 flex-col gap-5">
            {vista !== 'resumen' && <h1 className="font-display text-[28px] font-bold leading-[normal] text-hc-n-900">{titulo}</h1>}
            {exigeDosPasos && vista === 'resumen' && extraResumen}
            {contenido}
            {tarjetaArco}
            {!exigeDosPasos && vista === 'resumen' && extraResumen}
          </div>
        </div>
        {modales}
      </MainLayout>
    )
  }

  return vista === 'resumen' ? (
    <MainLayout variante="propia">
      {exigeDosPasos && <div className="pt-4">{extraResumen}</div>}
      {contenido}
      {tarjetaArco}
      {!exigeDosPasos && extraResumen}
      {modales}
    </MainLayout>
  ) : (
    <MainLayout variante="interna" titulo={titulo} esTituloPrincipal atras="/perfil">
      {contenido}
      {modales}
    </MainLayout>
  )
}
