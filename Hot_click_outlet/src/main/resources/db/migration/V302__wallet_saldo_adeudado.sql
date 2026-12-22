-- V302: deuda visible del negocio con HotClick en la billetera (F3b-001).
-- Una devolución de una venta cuyo dinero el negocio ya retiró no puede dejar el saldo disponible
-- negativo (CHECK). Lo que falta se guarda aquí y se descuenta de las próximas ventas acreditadas.
ALTER TABLE hot_click_wallet_tb ADD COLUMN IF NOT EXISTS saldo_adeudado BIGINT NOT NULL DEFAULT 0;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_wallet_saldo_adeudado_no_negativo') THEN
        ALTER TABLE hot_click_wallet_tb
            ADD CONSTRAINT ck_wallet_saldo_adeudado_no_negativo CHECK (saldo_adeudado >= 0);
    END IF;
END $$;
