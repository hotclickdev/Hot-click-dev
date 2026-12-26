-- V308: apariencia de la tienda pública (/tienda/:slug): tema elegido por el negocio, imagen de fondo y cómo se acomoda.
-- Aditiva e idempotente. Las tiendas existentes quedan sin tema ni fondo (NULL): se ven igual que antes.
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS tema_tienda VARCHAR(40) NULL;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS fondo_tienda_url VARCHAR(500) NULL;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS fondo_tienda_modo VARCHAR(12) NOT NULL DEFAULT 'cubrir';
