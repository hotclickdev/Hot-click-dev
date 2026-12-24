-- V306: política de devoluciones por producto (decisión del dueño, 2026-12-22).
-- Producto: ¿el negocio acepta cancelar con devolución cuando la preparación ya empezó? Por defecto NO (conservador:
-- el negocio tiene que marcarlo). En un producto personalizado no se usa: con la elaboración iniciada nunca se devuelve.
ALTER TABLE hot_click_producto_tb ADD COLUMN IF NOT EXISTS devolucion_en_preparacion BOOLEAN NOT NULL DEFAULT FALSE;

-- Línea del pedido: regla vigente al comprar (PERMITIDA, NO_PERMITIDA o PERSONALIZADO). Así un cambio posterior del
-- producto no altera lo ya vendido. NULL = pedido anterior a esta versión: se usa la regla actual del producto.
ALTER TABLE hot_click_pedido_item_tb ADD COLUMN IF NOT EXISTS regla_devolucion VARCHAR(20);
