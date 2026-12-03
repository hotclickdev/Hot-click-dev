package com.hotclick.repository;

import com.hotclick.model.ImagenModeracionEvento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ImagenModeracionEventoRepository extends JpaRepository<ImagenModeracionEvento, Long> {

    List<ImagenModeracionEvento> findByImagenIdOrderByIdAsc(Long imagenId);
}
