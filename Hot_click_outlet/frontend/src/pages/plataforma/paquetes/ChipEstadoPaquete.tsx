import { useTranslation } from 'react-i18next'
import { Chip, type TonoChip } from '../piezas'
import { estadoConocido } from './paquetesLogica'

const TONO: Record<string, TonoChip> = { ABIERTO: 'ok', CERRADO: 'neutro', ASIGNADO: 'azul' }

export function ChipEstadoPaquete({ estado }: { estado: string }) {
  const { t } = useTranslation()
  const conocido = estadoConocido(estado)
  return <Chip tono={conocido ? TONO[conocido] : 'neutro'}>{conocido ? t(`paquetesInventario.estados.${conocido}`) : estado}</Chip>
}
