import { useEffect } from 'react'
import { Navigate } from 'react-router-dom'
import useAsesorStore from './asesorStore'

/** Enlaces viejos a «Consultas con Hot»: vuelven al inicio del panel con el Asesor abierto. */
export default function AbrirAsesor({ inicio }: { inicio: string }) {
  const abrir = useAsesorStore((s) => s.abrir)
  useEffect(() => { abrir() }, [abrir])
  return <Navigate to={inicio} replace />
}
