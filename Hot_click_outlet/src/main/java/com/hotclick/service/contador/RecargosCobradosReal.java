package com.hotclick.service.contador;

import com.hotclick.repository.ObligacionFacturaPedidoRepository;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.OptionalLong;

/** Recargos de factura incumplida ya pagados por los negocios en el mes (V299). Sin dato si no hubo ninguno. */
@Component
@Primary
public class RecargosCobradosReal implements RecargosCobradosProvider {

    private final ObligacionFacturaPedidoRepository repo;

    public RecargosCobradosReal(ObligacionFacturaPedidoRepository repo) { this.repo = repo; }

    @Override
    public OptionalLong cobradoEnMes(YearMonth mes) {
        long v = repo.sumarPagadoEntre(mes.atDay(1).atStartOfDay(), mes.plusMonths(1).atDay(1).atStartOfDay());
        return v > 0 ? OptionalLong.of(v) : OptionalLong.empty();
    }
}
