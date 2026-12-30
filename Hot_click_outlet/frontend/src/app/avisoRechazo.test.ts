import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AxiosAdapter } from 'axios'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import api from '@/services/api'
import i18n from '@/i18n'
import AvisoRechazo from './AvisoRechazo'
import VendedorAvisos from './VendedorAvisos'
import { leerPerfilAviso } from './vendedorAvisosPerfil'

// En SSR zustand lee el estado inicial; se simula el store con el negocio ya RECHAZADO.
vi.mock('@/store/tenantStore', () => {
  const estado = { estadoEmpresa: 'RECHAZADO', visibilidadPublica: false, setEmpresaStatus: () => undefined }
  const hook = (sel: (s: typeof estado) => unknown) => sel(estado)
  hook.getState = () => estado
  return { default: hook }
})

/**
 * H-103: el negocio RECHAZADO ve el motivo en su panel.
 *
 * Forma real de GET /api/empresa/perfil: EmpresaPerfilController responde ResponseDTO.success("Perfil empresa", mapa)
 * con el mapa de EmpresaPerfilService.toSafeMap; para el dueño de un negocio RECHAZADO se agregan motivoRechazo y
 * fechaRechazo. El interceptor de services/api.ts desenvuelve `data`.
 */
const PERFIL_RECHAZADO = {
  id: 7,
  nombreEmpresa: 'Negocio de prueba',
  estadoEmpresa: 'RECHAZADO',
  visibilidadPublica: false,
  motivoRechazo: 'Faltan fotos del local',
  fechaRechazo: '2026-12-10T09:00:00',
}
const RESPUESTA = { success: true, message: 'Perfil empresa', data: PERFIL_RECHAZADO, timestamp: '2026-12-12T10:00:00' }

function servidorResponde(cuerpo: unknown): AxiosAdapter {
  return (config) => Promise.resolve({ status: 200, statusText: 'OK', data: cuerpo, headers: {}, config })
}

afterEach(() => {
  delete api.defaults.adapter
  void i18n.changeLanguage('es')
})

const html = (el: ReturnType<typeof createElement>) => renderToStaticMarkup(createElement(MemoryRouter, null, el))

describe('Aviso de negocio rechazado (H-103)', () => {
  it('lee el motivo de la respuesta real, después del interceptor de api.ts', async () => {
    api.defaults.adapter = servidorResponde(RESPUESTA)
    const { data } = await api.get<unknown>('/empresa/perfil')
    expect(leerPerfilAviso(data)).toEqual({
      estadoEmpresa: 'RECHAZADO', visibilidadPublica: false, ocultaPorPlataforma: false, motivoRechazo: 'Faltan fotos del local',
    })
  })

  it('también acepta el sobre sin desenvolver y trata el motivo vacío como ausente', () => {
    expect(leerPerfilAviso(RESPUESTA)?.motivoRechazo).toBe('Faltan fotos del local')
    expect(leerPerfilAviso({ ...PERFIL_RECHAZADO, motivoRechazo: '   ' })?.motivoRechazo).toBeNull()
    // Empleado o negocio aprobado: el servidor no manda el campo.
    expect(leerPerfilAviso({ id: 8, estadoEmpresa: 'ACTIVO' })?.motivoRechazo).toBeNull()
  })

  it('muestra «Tu solicitud fue rechazada: <motivo>» con la acción y el contacto de soporte', async () => {
    await i18n.changeLanguage('es')
    const out = html(createElement(AvisoRechazo, { motivo: 'Faltan fotos del local' }))
    expect(out).toContain('Tu solicitud fue rechazada: Faltan fotos del local')
    expect(out).toContain('Corregí lo que indica y escribinos para volver a enviarla.')
    expect(out).toContain('Escribir a soporte')
    expect(out).toMatch(/href="(https:\/\/wa\.me\/\d+|\/contacto)"/)
  })

  it('sin motivo muestra el texto genérico', async () => {
    await i18n.changeLanguage('es')
    expect(html(createElement(AvisoRechazo, { motivo: null }))).toContain('Tu solicitud fue rechazada.')
  })

  it('en y pt tienen sus textos', async () => {
    await i18n.changeLanguage('en')
    expect(html(createElement(AvisoRechazo, { motivo: 'x' }))).toContain('Your application was rejected: x')
    await i18n.changeLanguage('pt')
    expect(html(createElement(AvisoRechazo, { motivo: 'x' }))).toContain('Sua solicitação foi recusada: x')
  })

  it('VendedorAvisos ya no dice «estamos revisando» a un negocio RECHAZADO', async () => {
    await i18n.changeLanguage('es')
    const out = html(createElement(VendedorAvisos))
    expect(out).toContain('data-testid="aviso-rechazo"')
    expect(out).not.toContain('pendiente de aprobación')
  })
})
