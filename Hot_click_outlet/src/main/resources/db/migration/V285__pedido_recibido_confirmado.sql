-- V285 (16-dic-2026): el comprador confirma que recibió un pedido de envío propio.
--
-- Aditiva e idempotente. Con envío propio, el dinero del negocio se libera cuando el comprador confirma que recibió
-- (decisión del dueño 2026-12-16), no cuando el negocio marca «entregado». Nulo = todavía sin confirmar.
ALTER TABLE hot_click_pedido_tb
    ADD COLUMN IF NOT EXISTS recibido_confirmado_en TIMESTAMP;
