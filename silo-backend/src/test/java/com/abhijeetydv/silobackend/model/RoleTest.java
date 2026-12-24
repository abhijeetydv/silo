package com.abhijeetydv.silobackend.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleTest {

    @Test
    void allowedRolesFollowsHierarchy() {
        assertEquals(List.of(Role.INTERN), Role.INTERN.allowedRoles());
        assertEquals(List.of(Role.INTERN, Role.BACKEND), Role.BACKEND.allowedRoles());
        assertEquals(List.of(Role.INTERN, Role.BACKEND, Role.ADMIN), Role.ADMIN.allowedRoles());
    }

    @Test
    void canAccessEnforcesLeastPrivilege() {
        assertTrue(Role.INTERN.canAccess(Role.INTERN));
        assertFalse(Role.INTERN.canAccess(Role.BACKEND));
        assertFalse(Role.INTERN.canAccess(Role.ADMIN));

        assertTrue(Role.BACKEND.canAccess(Role.INTERN));
        assertTrue(Role.BACKEND.canAccess(Role.BACKEND));
        assertFalse(Role.BACKEND.canAccess(Role.ADMIN));

        assertTrue(Role.ADMIN.canAccess(Role.INTERN));
        assertTrue(Role.ADMIN.canAccess(Role.BACKEND));
        assertTrue(Role.ADMIN.canAccess(Role.ADMIN));

        assertFalse(Role.ADMIN.canAccess(null));
    }
}
