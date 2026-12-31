package com.hotclick.service.telegram;

import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.repository.EmpresaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class TelegramPlanConsulta {

    @Autowired private EmpresaRepository empresaRepository;

    // Transaccional: el plan es LAZY y el menú también se arma sin sesión (tras el commit de la vinculación, @Async).
    @Transactional(readOnly = true)
    boolean tieneCrm(Long empresaId) {
        Plan plan = planDe(empresaId);
        return plan != null && Boolean.TRUE.equals(plan.getTieneCrm());
    }

    @Transactional(readOnly = true)
    boolean tieneIa(Long empresaId) {
        Plan plan = planDe(empresaId);
        if (plan == null) return true;
        if (!Boolean.TRUE.equals(plan.getTieneAi())) return false;
        Integer creditos = plan.getMaxCreditosAi();
        return creditos == null || creditos != 0;
    }

    private Plan planDe(Long empresaId) {
        if (empresaId == null) return null;
        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        return empresa != null ? empresa.getPlan() : null;
    }
}
