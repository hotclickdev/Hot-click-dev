import { useTranslation } from 'react-i18next'
import Input from '@/components/ui/Input'
import PhoneField from '@/components/ui/PhoneField'
import type { ChangeEvent } from 'react'
import type { FormNegocio } from './registrarNegocioTypes'

/** Campos de nombre, teléfono y correo del negocio. */
export default function DatosNegocioFields({
  form, onCampo, onTelefono,
}: {
  form: FormNegocio
  onCampo: (field: keyof FormNegocio) => (e: ChangeEvent<HTMLInputElement>) => void
  onTelefono: (val: string) => void
}) {
  const { t } = useTranslation()
  return (
    <>
      <Input
        label="Nombre del negocio *"
        placeholder="Ej: Mi Tienda Tica"
        value={form.nombreEmpresa}
        onChange={onCampo('nombreEmpresa')}
        required
      />
      <Input
        label="Nombre comercial (opcional)"
        placeholder={t('register.negocio.nombreComercialPlaceholder')}
        value={form.nombreComercial}
        onChange={onCampo('nombreComercial')}
      />
      <PhoneField
        label={t('fijos.registro.telefonoNegocioOpcional')}
        value={form.telefonoEmpresa}
        onChange={onTelefono}
      />
      <Input
        label="Correo del negocio"
        type="email"
        value={form.correoEmpresa}
        onChange={onCampo('correoEmpresa')}
        placeholder="negocio@ejemplo.com"
      />
    </>
  )
}
