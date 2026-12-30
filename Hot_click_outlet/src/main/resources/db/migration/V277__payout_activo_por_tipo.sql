-- V277: un payout activo por empresa Y por tipo de liquidacion (S-047).
--
-- V81 creo uq_payout_activo_por_empresa: un solo payout PENDIENTE o EN_PROCESO por empresa,
-- sin mirar el tipo. Desde V169 hay tres liquidaciones independientes (MANUAL, TARJETA y
-- CONTRA_ENTREGA). Si el dia de corte de tarjeta tambien habia contra entrega por liquidar,
-- el payout de contra entrega ocupaba el unico lugar y la liquidacion de tarjeta fallaba
-- contra el indice: el negocio esperaba hasta el siguiente corte (15 dias o un mes).
--
-- El indice nuevo mantiene la garantia de V81 (nunca dos payouts abiertos del mismo tipo para
-- la misma empresa) pero deja convivir un payout abierto de cada tipo.
--
-- Idempotente y sin tocar filas: el indice nuevo es menos estricto que el anterior, asi que
-- cualquier dato que cumplia V81 lo cumple tambien. Primero se crea el nuevo y despues se
-- quita el viejo, para que no haya un momento sin proteccion.

CREATE UNIQUE INDEX IF NOT EXISTS uq_payout_activo_por_empresa_tipo
    ON hot_click_payout_request_tb (fk_id_empresa, tipo_liquidacion)
    WHERE estado IN ('PENDIENTE', 'EN_PROCESO');

DROP INDEX IF EXISTS uq_payout_activo_por_empresa;
