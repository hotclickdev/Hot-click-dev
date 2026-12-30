-- V307: marca «oculta por la plataforma» (S-984-1). Si un administrador oculta la tienda, el dueño no la puede republicar.
-- Aditiva e idempotente. Las tiendas ya ocultas quedan en FALSE: antes no se guardaba quién las ocultó.
ALTER TABLE hot_click_empresa_tb
    ADD COLUMN IF NOT EXISTS oculta_por_plataforma BOOLEAN NOT NULL DEFAULT FALSE;
