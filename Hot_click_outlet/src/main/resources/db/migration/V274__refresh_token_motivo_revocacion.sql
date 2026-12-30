-- H-41: hasta 5 dispositivos con sesión a la vez. Se guarda por qué se revocó cada refresh token para que un
-- dispositivo cerrado por el límite no dispare la alarma de reuso (que revoca todas las sesiones) y el SPA le avise.
-- Valores: ROTADO, LOGOUT, LIMITE_DISPOSITIVOS, TODAS. Null en filas anteriores.
ALTER TABLE hot_click_refresh_token_tb ADD COLUMN IF NOT EXISTS motivo_revocacion VARCHAR(30);
