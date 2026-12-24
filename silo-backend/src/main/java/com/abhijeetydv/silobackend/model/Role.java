package com.abhijeetydv.silobackend.model;

import java.util.Arrays;
import java.util.List;

/**
 * Privilege hierarchy for Silo access control: INTERN < BACKEND < ADMIN.
 */
public enum Role {
    INTERN(1),
    BACKEND(2),
    ADMIN(3);

    private final int level;

    Role(int level) {
        this.level = level;
    }

    /**
     * Returns all roles this role is permitted to read.
     */
    public List<Role> allowedRoles() {
        return Arrays.stream(values())
                .filter(candidate -> candidate.level <= this.level)
                .toList();
    }

    /**
     * Returns true when this role is at least as privileged as {@code requiredRole}.
     */
    public boolean canAccess(Role requiredRole) {
        return requiredRole != null && this.level >= requiredRole.level;
    }
}
