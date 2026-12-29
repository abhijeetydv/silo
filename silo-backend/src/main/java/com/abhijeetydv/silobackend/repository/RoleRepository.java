package com.abhijeetydv.silobackend.repository;

import com.abhijeetydv.silobackend.model.RoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RoleRepository extends JpaRepository<RoleEntity, Long> {

    Optional<RoleEntity> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    List<RoleEntity> findAllByOrderByIdAsc();

    List<RoleEntity> findByActiveTrueOrderByIdAsc();

    long countByIsAdminTrueAndActiveTrue();
}
