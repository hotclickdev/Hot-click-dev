-- V309: receptor de la factura electrónica capturado en la caja (POS).
-- Aditiva e idempotente: columnas NULL; las ventas y sesiones existentes quedan sin receptor y se emiten igual que antes.
ALTER TABLE hot_click_pedido_tb ADD COLUMN IF NOT EXISTS receptor_factura_tipo VARCHAR(2) NULL;
ALTER TABLE hot_click_pedido_tb ADD COLUMN IF NOT EXISTS receptor_factura_identificacion VARCHAR(20) NULL;
ALTER TABLE hot_click_pedido_tb ADD COLUMN IF NOT EXISTS receptor_factura_nombre VARCHAR(100) NULL;
ALTER TABLE hot_click_pedido_tb ADD COLUMN IF NOT EXISTS receptor_factura_correo VARCHAR(160) NULL;
ALTER TABLE hot_click_pos_qr_sesion_tb ADD COLUMN IF NOT EXISTS receptor_factura_tipo VARCHAR(2) NULL;
ALTER TABLE hot_click_pos_qr_sesion_tb ADD COLUMN IF NOT EXISTS receptor_factura_identificacion VARCHAR(20) NULL;
ALTER TABLE hot_click_pos_qr_sesion_tb ADD COLUMN IF NOT EXISTS receptor_factura_nombre VARCHAR(100) NULL;
ALTER TABLE hot_click_pos_qr_sesion_tb ADD COLUMN IF NOT EXISTS receptor_factura_correo VARCHAR(160) NULL;
