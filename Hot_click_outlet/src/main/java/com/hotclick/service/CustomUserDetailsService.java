package com.hotclick.service;

import com.hotclick.utils.CorreoEnmascarado;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PermisoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.HotclickUserDetails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import com.hotclick.utils.Constants;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private static final Logger log = LoggerFactory.getLogger(CustomUserDetailsService.class);

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private PermisoRepository permisoRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String correo) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + correo));

        // Solo cuentas activas (estado 1): eliminado, suspendido, inactivo o pendiente no se autentican con un JWT vivo.
        if (!Integer.valueOf(Constants.ESTADO_ACTIVO).equals(usuario.getEstado())) {
            throw new DisabledException("Cuenta no activa");
        }

        // Sin hash no hay credencial: fail-closed (el filtro lo trata como cuenta no activa → 401 limpio).
        if (usuario.getContrasenaHash() == null || usuario.getContrasenaHash().isBlank()) {
            log.warn("Cuenta id={} sin contraseña almacenada: no se autentica", usuario.getId());
            throw new DisabledException("Cuenta sin credenciales");
        }

        List<GrantedAuthority> authorities = new ArrayList<>();

        usuario.getRoles().forEach(rol ->
            authorities.add(new SimpleGrantedAuthority("ROLE_" + rol.getNombreRol())));

        try {
            permisoRepository.findPermisosByUsuarioId(usuario.getId())
                .forEach(p -> authorities.add(new SimpleGrantedAuthority(p)));
        } catch (DataAccessException ex) {
            log.warn("No se pudieron cargar permisos para {}: {}", CorreoEnmascarado.enmascarar(correo), ex.getMessage());
        }

        return new HotclickUserDetails(usuario.getCorreo(), usuario.getContrasenaHash(), authorities,
            usuario.getSesionesInvalidadasEn());
    }
}
