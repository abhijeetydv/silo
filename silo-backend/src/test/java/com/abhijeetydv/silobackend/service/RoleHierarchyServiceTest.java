package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.CreateRoleRequest;
import com.abhijeetydv.silobackend.dto.UpdateRoleRequest;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdgeId;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class RoleHierarchyServiceTest {

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private RoleHierarchyRepository roleHierarchyRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DocumentRepository documentRepository;

    private RoleHierarchyService service;

    private final Map<Long, RoleEntity> rolesById = new LinkedHashMap<>();
    private final List<RoleHierarchyEdge> edges = new ArrayList<>();
    private final AtomicLong nextId = new AtomicLong(1);

    private RoleEntity admin;
    private RoleEntity engineering;
    private RoleEntity backend;
    private RoleEntity devops;
    private RoleEntity intern;
    private RoleEntity finance;

    @BeforeEach
    void setUp() {
        rolesById.clear();
        edges.clear();
        nextId.set(1);

        service = new RoleHierarchyService(
                roleRepository, roleHierarchyRepository, userRepository, documentRepository, null);

        lenient().when(roleRepository.save(any(RoleEntity.class))).thenAnswer(inv -> {
            RoleEntity r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId(nextId.getAndIncrement());
            }
            rolesById.put(r.getId(), r);
            return r;
        });
        lenient().when(roleRepository.saveAndFlush(any(RoleEntity.class))).thenAnswer(inv -> {
            RoleEntity r = inv.getArgument(0);
            rolesById.put(r.getId(), r);
            return r;
        });
        lenient().when(roleRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(rolesById.get(inv.<Long>getArgument(0))));
        lenient().when(roleRepository.findByNameIgnoreCase(anyString())).thenAnswer(inv -> {
            String n = inv.getArgument(0);
            return rolesById.values().stream().filter(r -> r.getName().equalsIgnoreCase(n)).findFirst();
        });
        lenient().when(roleRepository.existsByNameIgnoreCase(anyString())).thenAnswer(inv -> {
            String n = inv.getArgument(0);
            return rolesById.values().stream().anyMatch(r -> r.getName().equalsIgnoreCase(n));
        });
        lenient().when(roleRepository.findByActiveTrueOrderByIdAsc()).thenAnswer(inv -> rolesById.values().stream()
                .filter(RoleEntity::isActive)
                .sorted(Comparator.comparing(RoleEntity::getId))
                .toList());
        lenient().when(roleRepository.countByIsAdminTrueAndActiveTrue()).thenAnswer(inv -> rolesById.values().stream()
                .filter(r -> r.isAdmin() && r.isActive())
                .count());

        lenient().when(roleHierarchyRepository.findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc())
                .thenAnswer(inv -> List.copyOf(edges));
        lenient().when(roleHierarchyRepository.existsByIdParentRoleIdAndIdChildRoleId(anyLong(), anyLong()))
                .thenAnswer(inv -> {
                    Long p = inv.getArgument(0);
                    Long c = inv.getArgument(1);
                    return edges.stream().anyMatch(e -> e.getId().getParentRoleId().equals(p) && e.getId().getChildRoleId().equals(c));
                });
        lenient().when(roleHierarchyRepository.countByIdParentRoleIdOrIdChildRoleId(anyLong(), anyLong()))
                .thenAnswer(inv -> {
                    Long id1 = inv.getArgument(0);
                    Long id2 = inv.getArgument(1);
                    return edges.stream().filter(e -> e.getId().getParentRoleId().equals(id1) || e.getId().getChildRoleId().equals(id2)).count();
                });
        lenient().when(roleHierarchyRepository.save(any(RoleHierarchyEdge.class))).thenAnswer(inv -> {
            RoleHierarchyEdge edge = inv.getArgument(0);
            edges.add(edge);
            return edge;
        });

        admin = seedRole("ADMIN", "Administrator", true);
        engineering = seedRole("ENGINEERING", "Engineering", false);
        backend = seedRole("BACKEND", "Backend", false);
        devops = seedRole("DEVOPS", "DevOps", false);
        intern = seedRole("INTERN", "Intern", false);
        finance = seedRole("FINANCE", "Finance", false);

        // Branching DAG:
        // ADMIN -> ENGINEERING -> {BACKEND, DEVOPS} -> INTERN
        // FINANCE is unrelated
        service.addEdge(admin.getId(), engineering.getId());
        service.addEdge(engineering.getId(), backend.getId());
        service.addEdge(engineering.getId(), devops.getId());
        service.addEdge(backend.getId(), intern.getId());
        service.addEdge(devops.getId(), intern.getId());
    }

    private RoleEntity seedRole(String name, String displayName, boolean isAdmin) {
        var resp = service.createRole(new CreateRoleRequest(name, displayName, isAdmin));
        return rolesById.get(resp.id());
    }

    @Test
    void computesBranchingDagAccessClosureWithSiblingIsolationAndUnrelatedRoles() {
        // Direct parent-child & shared descendant
        assertEquals(Set.of("BACKEND", "INTERN"), service.getAccessibleRoleNames("BACKEND"));
        assertEquals(Set.of("DEVOPS", "INTERN"), service.getAccessibleRoleNames("DEVOPS"));

        // Sibling isolation
        assertFalse(service.canAccess("BACKEND", "DEVOPS"));
        assertFalse(service.canAccess("DEVOPS", "BACKEND"));

        // Multi-level branching descendant access
        assertEquals(
                Set.of("ENGINEERING", "BACKEND", "DEVOPS", "INTERN"),
                service.getAccessibleRoleNames("ENGINEERING"));

        // Unrelated role isolated
        assertEquals(Set.of("FINANCE"), service.getAccessibleRoleNames("FINANCE"));
        assertFalse(service.canAccess("ENGINEERING", "FINANCE"));

        // Admin does NOT automatically see unrelated FINANCE without explicit edge
        assertFalse(service.canAccess("ADMIN", "FINANCE"));
        assertTrue(service.canAccess("ADMIN", "INTERN"));
    }

    @Test
    void rejectsSelfEdgeDuplicateEdgeCycleAndPrivilegeEscalation() {
        // Self-edge
        ResponseStatusException selfEx = assertThrows(
                ResponseStatusException.class,
                () -> service.addEdge(backend.getId(), backend.getId()));
        assertEquals(HttpStatus.BAD_REQUEST, selfEx.getStatusCode());

        // Duplicate edge
        ResponseStatusException dupEx = assertThrows(
                ResponseStatusException.class,
                () -> service.addEdge(backend.getId(), intern.getId()));
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());

        // Cycle: INTERN -> ENGINEERING would create ENGINEERING -> BACKEND -> INTERN -> ENGINEERING
        ResponseStatusException cycleEx = assertThrows(
                ResponseStatusException.class,
                () -> service.addEdge(intern.getId(), engineering.getId()));
        assertEquals(HttpStatus.CONFLICT, cycleEx.getStatusCode());

        // Privilege escalation: non-admin role cannot inherit from admin role
        ResponseStatusException privEx = assertThrows(
                ResponseStatusException.class,
                () -> service.addEdge(finance.getId(), admin.getId()));
        assertEquals(HttpStatus.BAD_REQUEST, privEx.getStatusCode());
    }

    @Test
    void blocksUnsafeDeactivationAndDeletionAndExcludesInactiveRoles() {
        // Cannot deactivate role referenced by edges
        ResponseStatusException edgeBusy = assertThrows(
                ResponseStatusException.class,
                () -> service.updateRole(intern.getId(), new UpdateRoleRequest(null, false)));
        assertEquals(HttpStatus.CONFLICT, edgeBusy.getStatusCode());

        // Cannot deactivate role assigned to users
        lenient().when(userRepository.countByRoleId(finance.getId())).thenReturn(1L);
        ResponseStatusException userBusy = assertThrows(
                ResponseStatusException.class,
                () -> service.updateRole(finance.getId(), new UpdateRoleRequest(null, false)));
        assertEquals(HttpStatus.CONFLICT, userBusy.getStatusCode());

        // Safe deactivation of unreferenced role
        lenient().when(userRepository.countByRoleId(finance.getId())).thenReturn(0L);
        lenient().when(documentRepository.countByDefaultRoleId(finance.getId())).thenReturn(0L);
        service.updateRole(finance.getId(), new UpdateRoleRequest(null, false));
        assertEquals(Set.of(), service.getAccessibleRoleNames("FINANCE"));
        assertFalse(service.canAccess("FINANCE", "FINANCE"));

        // Edges involving inactive role rejected
        ResponseStatusException inactiveEdge = assertThrows(
                ResponseStatusException.class,
                () -> service.addEdge(admin.getId(), finance.getId()));
        assertEquals(HttpStatus.CONFLICT, inactiveEdge.getStatusCode());

        // Cannot deactivate last active admin
        ResponseStatusException lastAdmin = assertThrows(
                ResponseStatusException.class,
                () -> service.updateRole(admin.getId(), new UpdateRoleRequest(null, false)));
        assertEquals(HttpStatus.CONFLICT, lastAdmin.getStatusCode());
    }
}
