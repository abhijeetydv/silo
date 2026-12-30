package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.CreateRoleRequest;
import com.abhijeetydv.silobackend.dto.RoleEdgeResponse;
import com.abhijeetydv.silobackend.dto.RoleResponse;
import com.abhijeetydv.silobackend.dto.UpdateRoleRequest;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdgeId;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Manages persistent roles, DAG hierarchy edges, cycle prevention, and transitive access closures.
 */
@Service
public class RoleHierarchyService {

    private static final Pattern ROLE_NAME_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,63}$");
    private static final long HIERARCHY_ADVISORY_LOCK_KEY = 918273645L;

    private final RoleRepository roleRepository;
    private final RoleHierarchyRepository roleHierarchyRepository;
    private final UserRepository userRepository;
    private final DocumentRepository documentRepository;
    private final JdbcTemplate jdbcTemplate;

    private final Map<String, Set<String>> closureCache = new ConcurrentHashMap<>();

    @Autowired
    public RoleHierarchyService(
            RoleRepository roleRepository,
            RoleHierarchyRepository roleHierarchyRepository,
            UserRepository userRepository,
            DocumentRepository documentRepository,
            @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.roleRepository = roleRepository;
        this.roleHierarchyRepository = roleHierarchyRepository;
        this.userRepository = userRepository;
        this.documentRepository = documentRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public Set<String> getAccessibleRoleNames(String roleName) {
        String normalized = normalizeOptionalRoleName(roleName);
        if (normalized == null) {
            return Set.of();
        }
        Set<String> cached = closureCache.get(normalized);
        if (cached != null) {
            return cached;
        }

        List<RoleEntity> activeRoles = roleRepository.findByActiveTrueOrderByIdAsc();
        Map<Long, RoleEntity> activeById = new HashMap<>();
        RoleEntity startRole = null;
        for (RoleEntity role : activeRoles) {
            activeById.put(role.getId(), role);
            if (role.getName().equalsIgnoreCase(normalized)) {
                startRole = role;
            }
        }
        if (startRole == null) {
            return Set.of();
        }

        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (RoleHierarchyEdge edge : roleHierarchyRepository.findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc()) {
            Long parentId = edge.getId().getParentRoleId();
            Long childId = edge.getId().getChildRoleId();
            if (activeById.containsKey(parentId) && activeById.containsKey(childId)) {
                childrenByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(childId);
            }
        }

        Set<Long> visitedIds = new HashSet<>();
        Set<String> accessibleNames = new LinkedHashSet<>();
        Queue<Long> queue = new ArrayDeque<>();
        queue.add(startRole.getId());
        visitedIds.add(startRole.getId());

        while (!queue.isEmpty()) {
            Long currentId = queue.poll();
            RoleEntity current = activeById.get(currentId);
            if (current != null) {
                accessibleNames.add(current.getName());
            }
            for (Long childId : childrenByParent.getOrDefault(currentId, List.of())) {
                if (visitedIds.add(childId)) {
                    queue.add(childId);
                }
            }
        }

        Set<String> result = Collections.unmodifiableSet(accessibleNames);
        closureCache.put(normalized, result);
        return result;
    }

    @Transactional(readOnly = true)
    public boolean canAccess(String callerRoleName, String requiredRoleName) {
        String required = normalizeOptionalRoleName(requiredRoleName);
        if (required == null) {
            return false;
        }
        return getAccessibleRoleNames(callerRoleName).contains(required);
    }

    @Transactional(readOnly = true)
    public RoleEntity requireActiveRole(String roleName) {
        String normalized = normalizeOptionalRoleName(roleName);
        if (normalized == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Role name is required");
        }
        RoleEntity role = roleRepository.findByNameIgnoreCase(normalized)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown role: " + normalized));
        if (!role.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role is inactive: " + role.getName());
        }
        return role;
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles() {
        return roleRepository.findAllByOrderByIdAsc().stream()
                .map(RoleResponse::from)
                .toList();
    }

    @Transactional
    public RoleResponse createRole(CreateRoleRequest request) {
        String normalizedName = validateRoleName(request.name());
        String displayName = request.displayName() == null ? "" : request.displayName().trim();
        if (displayName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Display name is required");
        }
        if (roleRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role already exists: " + normalizedName);
        }

        RoleEntity saved = roleRepository.save(RoleEntity.builder()
                .name(normalizedName)
                .displayName(displayName)
                .active(true)
                .isAdmin(request.isAdmin())
                .build());
        invalidateCacheAfterCommit();
        return RoleResponse.from(saved);
    }

    @Transactional
    public RoleResponse updateRole(Long roleId, UpdateRoleRequest request) {
        RoleEntity role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found"));
        if (role.isImmutable()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Protected showcase role cannot be modified");
        }

        if (request.displayName() != null) {
            String trimmed = request.displayName().trim();
            if (trimmed.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Display name cannot be blank");
            }
            role.setDisplayName(trimmed);
        }

        if (request.active() != null && request.active() != role.isActive()) {
            if (!request.active()) {
                ensureRoleSafeToDeactivateOrDelete(role, "deactivate");
            }
            role.setActive(request.active());
        }

        RoleEntity saved = roleRepository.saveAndFlush(role);
        invalidateCacheAfterCommit();
        return RoleResponse.from(saved);
    }

    @Transactional
    public void deleteRole(Long roleId) {
        RoleEntity role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role not found"));
        if (role.isImmutable()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Protected showcase role cannot be deleted");
        }
        ensureRoleSafeToDeactivateOrDelete(role, "delete");
        roleRepository.delete(role);
        invalidateCacheAfterCommit();
    }

    @Transactional(readOnly = true)
    public List<RoleEdgeResponse> listEdges() {
        return roleHierarchyRepository.findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc().stream()
                .map(RoleEdgeResponse::from)
                .toList();
    }

    @Transactional
    public RoleEdgeResponse addEdge(Long parentRoleId, Long childRoleId) {
        if (parentRoleId == null || childRoleId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parent and child role IDs are required");
        }
        if (parentRoleId.equals(childRoleId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Self-referencing role edges are not allowed");
        }

        acquireHierarchyAdvisoryLock();

        RoleEntity parent = roleRepository.findById(parentRoleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Parent role not found"));
        RoleEntity child = roleRepository.findById(childRoleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Child role not found"));

        if (parent.isImmutable() || child.isImmutable()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Hierarchy edges involving protected showcase roles cannot be modified");
        }

        if (!parent.isActive() || !child.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hierarchy edges cannot involve inactive roles");
        }
        if (roleHierarchyRepository.existsByIdParentRoleIdAndIdChildRoleId(parentRoleId, childRoleId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role hierarchy edge already exists");
        }
        if (!parent.isAdmin() && child.isAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Non-administrator role cannot inherit from an administrator role");
        }

        if (isReachable(childRoleId, parentRoleId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Adding edge would create a cycle in the role hierarchy");
        }

        RoleHierarchyEdge saved = roleHierarchyRepository.save(RoleHierarchyEdge.builder()
                .id(new RoleHierarchyEdgeId(parentRoleId, childRoleId))
                .parentRole(parent)
                .childRole(child)
                .build());
        invalidateCacheAfterCommit();
        return RoleEdgeResponse.from(saved);
    }

    @Transactional
    public void removeEdge(Long parentRoleId, Long childRoleId) {
        if (parentRoleId == null || childRoleId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parent and child role IDs are required");
        }
        acquireHierarchyAdvisoryLock();
        RoleHierarchyEdge edge = roleHierarchyRepository.findById(new RoleHierarchyEdgeId(parentRoleId, childRoleId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Role hierarchy edge not found"));
        if (edge.isImmutable()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Protected showcase hierarchy edge cannot be removed");
        }
        roleHierarchyRepository.deleteByIdParentRoleIdAndIdChildRoleId(parentRoleId, childRoleId);
        invalidateCacheAfterCommit();
    }

    public void clearCache() {
        closureCache.clear();
    }

    private void ensureRoleSafeToDeactivateOrDelete(RoleEntity role, String action) {
        Long roleId = role.getId();
        if (role.isAdmin() && roleRepository.countByIsAdminTrueAndActiveTrue() <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot " + action + " the last active administrator role");
        }
        if (userRepository.countByRoleId(roleId) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot " + action + " role while users are assigned to it");
        }
        if (documentRepository.countByDefaultRoleId(roleId) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot " + action + " role while documents are assigned to it");
        }
        if (roleHierarchyRepository.countByIdParentRoleIdOrIdChildRoleId(roleId, roleId) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot " + action + " role while hierarchy edges reference it");
        }
    }

    private boolean isReachable(Long startRoleId, Long targetRoleId) {
        Map<Long, List<Long>> adjacency = new HashMap<>();
        for (RoleHierarchyEdge edge : roleHierarchyRepository.findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc()) {
            adjacency.computeIfAbsent(edge.getId().getParentRoleId(), ignored -> new ArrayList<>())
                    .add(edge.getId().getChildRoleId());
        }

        Set<Long> visited = new HashSet<>();
        Queue<Long> queue = new ArrayDeque<>();
        queue.add(startRoleId);
        visited.add(startRoleId);

        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (current.equals(targetRoleId)) {
                return true;
            }
            for (Long next : adjacency.getOrDefault(current, List.of())) {
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    private void acquireHierarchyAdvisoryLock() {
        if (jdbcTemplate != null) {
            jdbcTemplate.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, HIERARCHY_ADVISORY_LOCK_KEY);
        }
    }

    private void invalidateCacheAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    closureCache.clear();
                }
            });
        } else {
            closureCache.clear();
        }
    }

    private String validateRoleName(String rawName) {
        String normalized = normalizeOptionalRoleName(rawName);
        if (normalized == null || !ROLE_NAME_PATTERN.matcher(normalized).matches()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Role name must start with a letter and contain only A-Z, 0-9, or _ (2-64 chars)");
        }
        return normalized;
    }

    private String normalizeOptionalRoleName(String rawName) {
        if (rawName == null) {
            return null;
        }
        String trimmed = rawName.trim().toUpperCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
