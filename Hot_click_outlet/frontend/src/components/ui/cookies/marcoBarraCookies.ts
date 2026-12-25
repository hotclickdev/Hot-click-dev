import { BOTTOM_BANNER_COOKIES } from './posicionBannerCookies'

/** Caja fija de la barra: la comparten la versión animada y la que no. */
export const MARCO_BARRA_COOKIES = {
  className: 'fixed inset-x-3 z-[65] mx-auto flex max-w-[480px] flex-col gap-3 rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-3 shadow-[0_8px_24px_rgba(0,0,0,0.12)] sm:inset-x-auto sm:left-6 sm:mx-0 sm:max-w-none sm:flex-row sm:items-center sm:gap-4 sm:py-2 lg:!bottom-6',
  style: { bottom: BOTTOM_BANNER_COOKIES },
}
