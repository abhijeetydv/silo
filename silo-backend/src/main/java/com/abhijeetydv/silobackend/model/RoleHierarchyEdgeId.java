package com.abhijeetydv.silobackend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class RoleHierarchyEdgeId implements Serializable {

    @Column(name = "parent_role_id", nullable = false)
    private Long parentRoleId;

    @Column(name = "child_role_id", nullable = false)
    private Long childRoleId;
}
