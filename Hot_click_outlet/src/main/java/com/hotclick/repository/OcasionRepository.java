package com.hotclick.repository;

import com.hotclick.model.Ocasion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OcasionRepository extends JpaRepository<Ocasion, Long> {

    List<Ocasion> findByActivoTrueOrderByOrdenAscIdAsc();

    Optional<Ocasion> findBySlugAndActivoTrue(String slug);

    List<Ocasion> findAllByOrderByOrdenAscIdAsc();

    boolean existsBySlug(String slug);

    List<Ocasion> findBySlugInAndActivoTrue(java.util.Collection<String> slugs);
}
