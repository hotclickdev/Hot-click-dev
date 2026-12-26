import { createRoot } from 'react-dom/client'
import { MemoryRouter } from 'react-router-dom'
import '@/index.css'
import { cargarTextosResto } from '@/i18n'
import { ToastProvider } from '@/components/ui/Toast'
import Galeria from './Galeria'

// Entrada de la galería local: ver Galeria.tsx
document.documentElement.classList.toggle('dark', new URLSearchParams(location.search).get('oscuro') === '1')

void cargarTextosResto().then(() => {
  createRoot(document.getElementById('root')!).render(
    <MemoryRouter>
      <ToastProvider><Galeria /></ToastProvider>
    </MemoryRouter>,
  )
})
