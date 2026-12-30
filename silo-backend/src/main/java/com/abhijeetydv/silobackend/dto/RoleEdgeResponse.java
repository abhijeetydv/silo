package com.abhijeetydv.silobackend.dto;

import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;

public record RoleEdgeResponse(
        Long parentRoleId,
        String parentRoleName,
        Long childRoleId,
        String childRoleName,
        boolean isImmutable
) {
    public RoleEdgeResponse(
            Long parentRoleId,
            String parentRoleName,
            Long childRoleId,
            String childRoleName
    ) {
        this(parentRoleId, parentRoleName, childRoleId, childRoleName, false);
    }

    public static RoleEdgeResponse from(RoleHierarchyEdge edge) {
        return new RoleEdgeResponse(
                edge.getParentRole().getId(),
                edge.getParentRole().getName(),
                edge.getChildRole().getId(),
                edge.getChildRole().getName(),
                edge.isImmutable()
        );
    }
}
