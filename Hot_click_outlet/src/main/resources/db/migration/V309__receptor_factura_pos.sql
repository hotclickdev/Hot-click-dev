-- V309: receptor de la factura electrónica capturado en la caja (POS).
-- Aditiva e idempotente: columnas NULL; las ventas y sesiones existentes quedan sin receptor y se emiten igual que antes.
-- Un solo ALTER por tabla (un único lock) y lock_timeout: si hay una transacción larga, falla pronto en vez de dejar en cola las lecturas.
SET LOCAL lock_timeout = '5s';
ALTER TABLE hot_click_pedido_tb
    ADD COLUMN IF NOT EXISTS receptor_factura_tipo VARCHAR(2) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_identificacion VARCHAR(20) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_nombre VARCHAR(100) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_correo VARCHAR(160) NULL;
ALTER TABLE hot_click_pos_qr_sesion_tb
    ADD COLUMN IF NOT EXISTS receptor_factura_tipo VARCHAR(2) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_identificacion VARCHAR(20) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_nombre VARCHAR(100) NULL,
    ADD COLUMN IF NOT EXISTS receptor_factura_correo VARCHAR(160) NULL;
