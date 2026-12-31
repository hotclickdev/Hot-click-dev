<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-Bx5lPjZS.js
import{t as e}from"./authService-l31Dno6n.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
========
import{t as e}from"./authService-U_ivVYJu.js";async function t(t){await e.cerrarTodasSesiones(t.token),t.guardarAviso(),t.cerrarLocal(),t.navegar(`/login`)}async function n(t){t.token&&await e.logout(null,t.token).catch(()=>{}),t.cerrarLocal(),t.avisar?.(),t.navegar(t.destino??`/`)}export{t as n,n as t};
>>>>>>>> 32c8630:Hot_click_outlet/src/main/resources/static/assets/cerrarSesion-ByJw8p1E.js
