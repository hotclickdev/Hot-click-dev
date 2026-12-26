<<<<<<<< HEAD:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-BmenH6Zx.js
import{At as e}from"./marco-mYgRRmGV.js";import{f as t}from"./TarjetaContenido-DEC5noWq.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
========
import{At as e}from"./marco-5ENiI30x.js";import{f as t}from"./TarjetaContenido-CJHb5UAx.js";var n=6e4;function r(r,i=!0){let a=e({queryKey:[`contenido-publico`,`lista`,r.tipo??``,r.grupo??``,r.page??0,r.size??12],queryFn:()=>t.listar(r),enabled:i,staleTime:n,retry:!1});return{items:a.data?.items??[],cargando:a.isPending&&i,apagado:a.data===null}}export{r as t};
>>>>>>>> origin/master:Hot_click_outlet/src/main/resources/static/assets/useContenidoLista-B88i6TAL.js
