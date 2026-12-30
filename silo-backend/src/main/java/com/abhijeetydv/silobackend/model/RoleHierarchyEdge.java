package com.abhijeetydv.silobackend.model;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Directed edge PARENT -> CHILD in the role hierarchy DAG.
 */
@Entity
@Table(name = "role_hierarchy")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoleHierarchyEdge {

    @EmbeddedId
    private RoleHierarchyEdgeId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("parentRoleId")
    @JoinColumn(name = "parent_role_id", nullable = false)
    private RoleEntity parentRole;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("childRoleId")
    @JoinColumn(name = "child_role_id", nullable = false)
    private RoleEntity childRole;

    @Builder.Default
    @Column(name = "is_immutable", nullable = false)
    private boolean isImmutable = false;
}
