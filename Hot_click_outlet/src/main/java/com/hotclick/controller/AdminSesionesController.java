package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.auth.RevocarSesionesAdminService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Acción manual de un ADMIN al encender el 2FA obligatorio (ver docs/security/2fa-mfa.md). */
@RestController
@RequestMapping("/api/admin/sesiones-admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminSesionesController {

    private final RevocarSesionesAdminService revocarSesionesAdminService;

    public AdminSesionesController(RevocarSesionesAdminService revocarSesionesAdminService) {
        this.revocarSesionesAdminService = revocarSesionesAdminService;
    }

    @PostMapping("/revocar")
    public ResponseEntity<ResponseDTO> revocar(HttpServletResponse response) {
        return revocarSesionesAdminService.revocar(response);
    }
}
