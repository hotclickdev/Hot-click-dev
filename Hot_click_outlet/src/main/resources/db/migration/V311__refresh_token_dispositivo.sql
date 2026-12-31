-- Nombre corto del equipo de cada sesión ("Chrome · Android") para la pantalla «Sesiones abiertas».
-- Aditiva: las sesiones anteriores quedan en NULL y se muestran como equipo sin identificar.
ALTER TABLE hot_click_refresh_token_tb ADD COLUMN IF NOT EXISTS dispositivo VARCHAR(60) NULL;
