package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;

public record RoleEdgeResponse(
        Long parentRoleId,
        String parentRoleName,
        Long childRoleId,
        String childRoleName
) {
    public static RoleEdgeResponse from(RoleHierarchyEdge edge) {
        return new RoleEdgeResponse(
                edge.getParentRole().getId(),
                edge.getParentRole().getName(),
                edge.getChildRole().getId(),
                edge.getChildRole().getName()
        );
    }
}
