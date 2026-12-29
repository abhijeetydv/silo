package com.abhijeetydv.silobackend.repository;

import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdgeId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoleHierarchyRepository extends JpaRepository<RoleHierarchyEdge, RoleHierarchyEdgeId> {

    List<RoleHierarchyEdge> findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc();

    boolean existsByIdParentRoleIdAndIdChildRoleId(Long parentRoleId, Long childRoleId);

    long countByIdParentRoleIdOrIdChildRoleId(Long parentRoleId, Long childRoleId);

    void deleteByIdParentRoleIdAndIdChildRoleId(Long parentRoleId, Long childRoleId);
}
