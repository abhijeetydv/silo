package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.CreateRoleRequest;
import com.abhijeetydv.silobackend.dto.RoleEdgeRequest;
import com.abhijeetydv.silobackend.dto.RoleEdgeResponse;
import com.abhijeetydv.silobackend.dto.RoleResponse;
import com.abhijeetydv.silobackend.dto.UpdateRoleRequest;
import com.abhijeetydv.silobackend.service.RoleHierarchyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin-only endpoints for managing persistent roles and DAG hierarchy edges.
 */
@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
public class AdminRoleController {

    private final RoleHierarchyService roleHierarchyService;

    @GetMapping
    public ResponseEntity<List<RoleResponse>> listRoles() {
        return ResponseEntity.ok(roleHierarchyService.listRoles());
    }

    @PostMapping
    public ResponseEntity<RoleResponse> createRole(@Valid @RequestBody CreateRoleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roleHierarchyService.createRole(request));
    }

    @PatchMapping("/{roleId}")
    public ResponseEntity<RoleResponse> updateRole(
            @PathVariable Long roleId,
            @Valid @RequestBody UpdateRoleRequest request) {
        return ResponseEntity.ok(roleHierarchyService.updateRole(roleId, request));
    }

    @DeleteMapping("/{roleId}")
    public ResponseEntity<Void> deleteRole(@PathVariable Long roleId) {
        roleHierarchyService.deleteRole(roleId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/edges")
    public ResponseEntity<List<RoleEdgeResponse>> listEdges() {
        return ResponseEntity.ok(roleHierarchyService.listEdges());
    }

    @PostMapping("/edges")
    public ResponseEntity<RoleEdgeResponse> addEdge(@Valid @RequestBody RoleEdgeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(roleHierarchyService.addEdge(request.parentRoleId(), request.childRoleId()));
    }

    @DeleteMapping("/edges")
    public ResponseEntity<Void> removeEdge(
            @RequestParam Long parentRoleId,
            @RequestParam Long childRoleId) {
        roleHierarchyService.removeEdge(parentRoleId, childRoleId);
        return ResponseEntity.noContent().build();
    }
}
