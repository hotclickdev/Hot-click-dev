import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import Interruptor from '@/components/ui/sistema/Interruptor'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorConfigOLocal } from '@/pages/admin/configuracion/configUi'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import { cambiarPublicacion, puedeCambiarPublicacion } from './publicarTienda'

/** Publicar o pausar la tienda en el catálogo (E2E-VIS-01). Destino del aviso «Tu tienda está pausada». */
export default function PublicarTiendaSeccion() {
  const { t } = useTranslation()
  const toast = useToast()
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const estadoEmpresa = useTenantStore((s) => s.estadoEmpresa)
  const visibilidadPublica = useTenantStore((s) => s.visibilidadPublica)
  const [guardando, setGuardando] = useState(false)

  if (!puedeCambiarPublicacion({ estadoEmpresa, visibilidadPublica, rolEquipo })) return null
  const publicada = visibilidadPublica === true

  async function cambiar(publicar: boolean) {
    setGuardando(true)
    try {
      const visible = await cambiarPublicacion(publicar)
      toast({ message: t(visible ? 'admin.vendedor.negocio.publicadaOk' : 'admin.vendedor.negocio.pausadaOk'), type: 'success' })
    } catch (err: unknown) {
      console.error('[PublicarTiendaSeccion]', err)
      toast({ message: mensajeErrorConfigOLocal(err, t('admin.vendedor.negocio.publicarError')), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  return (
    <section className="mb-4 flex items-center justify-between gap-3 rounded-[14px] border border-hc-n-200 bg-hc-surface p-3.5">
      <div className="min-w-0">
        <p className="text-sm font-semibold text-hc-text">{t('admin.vendedor.negocio.publicar')}</p>
        <p className="mt-0.5 text-xs text-hc-muted">
          {t(publicada ? 'admin.vendedor.negocio.publicadaAyuda' : 'admin.vendedor.negocio.pausadaAyuda')}
        </p>
      </div>
      <Interruptor
        activo={publicada}
        onCambio={(v) => { void cambiar(v) }}
        etiqueta={t('admin.vendedor.negocio.publicar')}
        tamano="cookies"
        disabled={guardando}
      />
    </section>
  )
}
