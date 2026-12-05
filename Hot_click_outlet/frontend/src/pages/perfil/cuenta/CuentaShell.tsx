import type { ReactNode } from 'react'
import MainLayout from '@/layouts/MainLayout'
import type { DestinoAtras } from '@/components/comprador/header/tiposHeader'
import useAuthStore from '@/store/authStore'
import { useEsDesktop } from '@/hooks/useEsDesktop'
import MenuLateralCuenta, { type SeccionCuenta } from './MenuLateralCuenta'
import { useCerrarSesionCuenta } from './useCerrarSesionCuenta'

/** Cómo se dibuja la pantalla en móvil: `propia` (resumen) o barra interna con flecha atrás. */
export type MovilCuenta = 'propia' | {
  atras?: DestinoAtras
  barraInferior?: boolean
  acciones?: ReactNode
}

type CuentaShellProps = {
  seccion: SeccionCuenta
  /** Título de la sección: es el único `<h1>` en escritorio y el de la barra interna en móvil. */
  titulo: string
  /** El resumen no repite el título en escritorio (su cabecera ya es el saludo). */
  sinTitulo?: boolean
  movil?: MovilCuenta
  children: ReactNode
}

/**
 * Estructura común de las secciones de Mi cuenta (`/perfil`, pedidos, solicitudes, favoritos):
 * escritorio con header compacto, menú lateral de 260 px y columna de contenido en un contenedor de 1200 px;
 * móvil sin cambios (cada sección decide su barra con `movil`).
 */
export default function CuentaShell({ seccion, titulo, sinTitulo = false, movil = {}, children }: CuentaShellProps) {
  const esDesktop = useEsDesktop()
  const nombre = useAuthStore((s) => s.userName)
  const correo = useAuthStore((s) => s.userEmail)
  const cerrarSesion = useCerrarSesionCuenta()

  if (esDesktop) {
    return (
      <MainLayout encabezadoEscritorio="compacto">
        <div className="mx-auto flex w-[calc(100%-4rem)] max-w-[1200px] items-start gap-10 pb-10 pt-8">
          <MenuLateralCuenta activa={seccion} nombre={nombre} correo={correo} onCerrarSesion={cerrarSesion} />
          <div className="flex min-w-0 flex-1 flex-col gap-5">
            {!sinTitulo && <h1 className="font-display text-[28px] font-bold leading-[normal] text-hc-n-900">{titulo}</h1>}
            {children}
          </div>
        </div>
      </MainLayout>
    )
  }

  if (movil === 'propia') return <MainLayout variante="propia">{children}</MainLayout>
  return (
    <MainLayout
      variante="interna"
      titulo={titulo}
      esTituloPrincipal
      atras={movil.atras ?? '/perfil'}
      barraInferior={movil.barraInferior}
      acciones={movil.acciones}
    >
      {children}
    </MainLayout>
  )
}
