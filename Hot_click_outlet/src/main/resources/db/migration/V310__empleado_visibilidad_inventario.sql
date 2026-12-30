-- Qué ve el equipo (no el dueño) de inventario, en planes PyME y Negocio Plus. Aditiva: TRUE = igual que antes.
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS empleado_ve_bodega BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS empleado_ve_existencias BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS empleado_ve_costos BOOLEAN NOT NULL DEFAULT TRUE;
