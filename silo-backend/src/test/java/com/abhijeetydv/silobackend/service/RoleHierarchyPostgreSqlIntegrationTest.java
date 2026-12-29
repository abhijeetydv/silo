package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.CreateRoleRequest;
import com.abhijeetydv.silobackend.dto.RoleResponse;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies RoleHierarchyService DAG mutations, pg_advisory_xact_lock execution,
 * cycle/duplicate rejection, closure caching, and rollback safety against PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.pg.hierarchy.it", matches = "true")
class RoleHierarchyPostgreSqlIntegrationTest {

    @Autowired
    private RoleHierarchyService roleHierarchyService;

    @Autowired
    private RoleHierarchyRepository roleHierarchyRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void exercisesAddRemoveDuplicateCycleClosureAndRollbackAgainstPostgres() {
        String suffix = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String engName = "ENG_" + suffix;
        String devopsName = "DEVOPS_" + suffix;
        String qaName = "QA_" + suffix;

        RoleResponse engineering = roleHierarchyService.createRole(
                new CreateRoleRequest(engName, "Engineering", false));
        RoleResponse devops = roleHierarchyService.createRole(
                new CreateRoleRequest(devopsName, "DevOps", false));
        RoleResponse qa = roleHierarchyService.createRole(
                new CreateRoleRequest(qaName, "Quality Assurance", false));

        RoleResponse backend = roleHierarchyService.listRoles().stream()
                .filter(r -> "BACKEND".equals(r.name()))
                .findFirst()
                .orElseThrow();

        // Warm cache before mutations
        assertEquals(Set.of("BACKEND", "INTERN"), roleHierarchyService.getAccessibleRoleNames("BACKEND"));

        // Add edges (exercises pg_advisory_xact_lock via JdbcTemplate)
        roleHierarchyService.addEdge(engineering.id(), backend.id());
        roleHierarchyService.addEdge(engineering.id(), devops.id());
        roleHierarchyService.addEdge(devops.id(), qa.id());

        assertEquals(
                Set.of(engName, "BACKEND", "INTERN", devopsName, qaName),
                roleHierarchyService.getAccessibleRoleNames(engName));
        assertTrue(roleHierarchyService.canAccess(engName, qaName));
        assertFalse(roleHierarchyService.canAccess("BACKEND", devopsName));

        // Duplicate-edge rejection
        ResponseStatusException dupEx = assertThrows(
                ResponseStatusException.class,
                () -> roleHierarchyService.addEdge(engineering.id(), devops.id()));
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());

        // Cycle rejection: QA -> ENGINEERING would close ENGINEERING -> DEVOPS -> QA -> ENGINEERING
        ResponseStatusException cycleEx = assertThrows(
                ResponseStatusException.class,
                () -> roleHierarchyService.addEdge(qa.id(), engineering.id()));
        assertEquals(HttpStatus.CONFLICT, cycleEx.getStatusCode());

        // Remove edge and verify cache + closure update
        roleHierarchyService.removeEdge(devops.id(), qa.id());
        assertFalse(roleHierarchyService.canAccess(devopsName, qaName));
        assertFalse(roleHierarchyService.canAccess(engName, qaName));

        // Transaction rollback must not persist edge or leave stale cache state
        assertThrows(IllegalStateException.class, () -> transactionTemplate.executeWithoutResult(status -> {
            roleHierarchyService.addEdge(devops.id(), qa.id());
            throw new IllegalStateException("Force rollback after addEdge");
        }));

        assertFalse(roleHierarchyRepository.existsByIdParentRoleIdAndIdChildRoleId(devops.id(), qa.id()));
        assertFalse(roleHierarchyService.canAccess(devopsName, qaName));
        assertFalse(roleHierarchyService.canAccess(engName, qaName));
    }
}
