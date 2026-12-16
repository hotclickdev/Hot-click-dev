-- V279 (16-dic-2026): envío propio del negocio. Una bodega puede entregar ella misma sus pedidos.
--
-- Aditiva e idempotente. Sin envío propio (por defecto) todo sigue igual: el envío lo hace HotClick.
--   * envio_propio: el negocio hace el envío de los pedidos que salen de esta bodega.
--   * envio_propio_tarifa_crc: tarifa por viaje en colones fijada por el negocio. 0 = envío gratis.
-- El monto se calcula siempre en el servidor con esta columna; el checkout nunca confía en el monto del cliente.
ALTER TABLE hot_click_bodega_tb
    ADD COLUMN IF NOT EXISTS envio_propio BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE hot_click_bodega_tb
    ADD COLUMN IF NOT EXISTS envio_propio_tarifa_crc INT NOT NULL DEFAULT 0;
