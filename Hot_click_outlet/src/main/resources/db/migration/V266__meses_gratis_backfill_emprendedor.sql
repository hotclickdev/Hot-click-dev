-- V266 (29-nov-2026): meses gratis por plan (Emprendedor). Backfill idempotente (solo toca filas con la marca en NULL).
-- Desde esta version EMPRENDEDOR tambien tiene mes gratis (del negocio 71 en adelante, una vez por negocio). Para que no
-- se regale a quien ya pago Emprendedor antes de este cambio, se marca como usado a todo negocio con una suscripcion
-- Emprendedor cobrada por ONVO que llego a activarse (ACTIVO, PAST_DUE, CANCELADO o VENCIDO). Una suscripcion solo en
-- TRIAL, sin ONVO, o un negocio sin suscripcion NO cuenta. Los puestos del cupo (primeros 70) no se tocan.
UPDATE hot_click_empresa_tb e
   SET primer_mes_gratis_usado_en = NOW()
 WHERE e.primer_mes_gratis_usado_en IS NULL
   AND EXISTS (
        SELECT 1
          FROM hot_click_suscripcion_tb s
          JOIN hot_click_plan_tb p ON p.id_plan = s.fk_id_plan
         WHERE s.fk_id_empresa = e.id_empresa
           AND p.nombre = 'EMPRENDEDOR'
           AND s.onvo_subscription_id IS NOT NULL
           AND s.estado IN ('ACTIVO', 'PAST_DUE', 'CANCELADO', 'VENCIDO')
   );
