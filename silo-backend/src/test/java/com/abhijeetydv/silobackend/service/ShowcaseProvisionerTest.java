package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.DocumentSummaryResponse;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdge;
import com.abhijeetydv.silobackend.model.RoleHierarchyEdgeId;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleHierarchyRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShowcaseProvisionerTest {

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private RoleHierarchyRepository roleHierarchyRepository;

    @Mock
    private RoleHierarchyService roleHierarchyService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private DocumentRepository documentRepository;

    @Mock
    private DocumentService documentService;

    @Mock
    private TransactionTemplate transactionTemplate;

    private ShowcaseProvisioner provisioner;

    @BeforeEach
    void setUp() {
        provisioner = new ShowcaseProvisioner(
                roleRepository,
                roleHierarchyRepository,
                roleHierarchyService,
                userRepository,
                passwordEncoder,
                documentRepository,
                documentService,
                transactionTemplate
        );
    }

    private void stubTransactionTemplate() {
        doAnswer(invocation -> {
            Consumer<TransactionStatus> callback = invocation.getArgument(0);
            callback.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void provisionRolesAndHierarchy_createsAllRolesAndEdgesAsMutable_andPreservesExistingRecords() {
        stubTransactionTemplate();
        RoleEntity existingIntern = RoleEntity.builder()
                .id(1L)
                .name("INTERN")
                .displayName("Intern")
                .active(true)
                .isAdmin(false)
                .isImmutable(false)
                .build();
        RoleEntity existingBackend = RoleEntity.builder()
                .id(2L)
                .name("BACKEND")
                .displayName("Backend")
                .active(true)
                .isAdmin(false)
                .isImmutable(false)
                .build();
        RoleEntity existingAdmin = RoleEntity.builder()
                .id(3L)
                .name("ADMIN")
                .displayName("Administrator")
                .active(true)
                .isAdmin(true)
                .isImmutable(false)
                .build();

        Map<String, RoleEntity> storedRoles = new HashMap<>();
        storedRoles.put("INTERN", existingIntern);
        storedRoles.put("BACKEND", existingBackend);
        storedRoles.put("ADMIN", existingAdmin);
        AtomicLong nextRoleId = new AtomicLong(4L);

        when(roleRepository.findByNameIgnoreCase(any())).thenAnswer(inv -> {
            String name = inv.getArgument(0);
            return Optional.ofNullable(storedRoles.get(name));
        });
        when(roleRepository.save(any(RoleEntity.class))).thenAnswer(inv -> {
            RoleEntity role = inv.getArgument(0);
            if (role.getId() == null) {
                role.setId(nextRoleId.getAndIncrement());
            }
            storedRoles.put(role.getName(), role);
            return role;
        });

        RoleHierarchyEdgeId existingEdgeId = new RoleHierarchyEdgeId(existingBackend.getId(), existingIntern.getId());
        RoleHierarchyEdge existingEdge = RoleHierarchyEdge.builder()
                .id(existingEdgeId)
                .parentRole(existingBackend)
                .childRole(existingIntern)
                .isImmutable(false)
                .build();
        when(roleHierarchyRepository.findById(any(RoleHierarchyEdgeId.class))).thenAnswer(inv -> {
            RoleHierarchyEdgeId id = inv.getArgument(0);
            return existingEdgeId.equals(id) ? Optional.of(existingEdge) : Optional.empty();
        });
        when(roleHierarchyRepository.save(any(RoleHierarchyEdge.class))).thenAnswer(inv -> inv.getArgument(0));

        provisioner.provisionRolesAndHierarchy();

        ArgumentCaptor<RoleEntity> savedRolesCaptor = ArgumentCaptor.forClass(RoleEntity.class);
        verify(roleRepository, times(6)).save(savedRolesCaptor.capture());
        assertTrue(savedRolesCaptor.getAllValues().stream().noneMatch(RoleEntity::isImmutable));
        assertFalse(existingIntern.isImmutable());
        assertFalse(existingBackend.isImmutable());
        assertFalse(existingAdmin.isImmutable());

        ArgumentCaptor<RoleHierarchyEdge> savedEdgesCaptor = ArgumentCaptor.forClass(RoleHierarchyEdge.class);
        verify(roleHierarchyRepository, times(12)).save(savedEdgesCaptor.capture());
        List<RoleHierarchyEdge> savedEdges = savedEdgesCaptor.getAllValues();
        assertTrue(savedEdges.stream().noneMatch(RoleHierarchyEdge::isImmutable));
        assertFalse(existingEdge.isImmutable());

        List<String> expectedNewEdges = List.of(
                "ADMIN->ENGINEERING",
                "ADMIN->PRODUCT",
                "ADMIN->SUPPORT",
                "ENGINEERING->BACKEND",
                "ENGINEERING->FRONTEND",
                "ENGINEERING->DEVOPS",
                "ENGINEERING->SECURITY",
                "FRONTEND->INTERN",
                "DEVOPS->INTERN",
                "SECURITY->INTERN",
                "PRODUCT->INTERN",
                "SUPPORT->INTERN"
        );
        List<String> actualNewEdges = savedEdges.stream()
                .map(e -> e.getParentRole().getName() + "->" + e.getChildRole().getName())
                .toList();
        assertEquals(expectedNewEdges, actualNewEdges);

        // Guard against previously reversed ENGINEERING relationships and obsolete ADMIN->BACKEND edge
        assertFalse(actualNewEdges.contains("BACKEND->ENGINEERING"));
        assertFalse(actualNewEdges.contains("FRONTEND->ENGINEERING"));
        assertFalse(actualNewEdges.contains("DEVOPS->ENGINEERING"));
        assertFalse(actualNewEdges.contains("SECURITY->ENGINEERING"));
        assertFalse(actualNewEdges.contains("ENGINEERING->INTERN"));
        assertFalse(actualNewEdges.contains("ADMIN->BACKEND"));

        verify(roleHierarchyService).clearCache();
    }

    @Test
    void provisionAccounts_createsMissingAccountsAsMutable_andNeverModifiesExistingAccount() {
        stubTransactionTemplate();
        ReflectionTestUtils.setField(provisioner, "defaultPassword", "NeroPass!2026");

        RoleEntity adminRole = RoleEntity.builder().id(1L).name("ADMIN").displayName("Administrator").isAdmin(true).build();
        User existingAdmin = User.builder()
                .id(10L)
                .name("Existing Admin")
                .email("admin@nero.dev")
                .password("$2a$10$existinghash")
                .role(adminRole)
                .active(true)
                .isImmutable(false)
                .build();

        AtomicLong nextRoleId = new AtomicLong(2L);
        when(userRepository.findByEmail(any())).thenAnswer(inv -> {
            String email = inv.getArgument(0);
            return "admin@nero.dev".equals(email) ? Optional.of(existingAdmin) : Optional.empty();
        });
        when(passwordEncoder.encode("NeroPass!2026")).thenReturn("$2a$10$encodedNeroPass");
        when(roleRepository.findByNameIgnoreCase(any())).thenAnswer(inv -> {
            String name = inv.getArgument(0);
            return Optional.of(RoleEntity.builder()
                    .id(nextRoleId.getAndIncrement())
                    .name(name)
                    .displayName(name)
                    .active(true)
                    .isAdmin("ADMIN".equals(name))
                    .build());
        });
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        provisioner.provisionAccounts();

        ArgumentCaptor<User> savedUsersCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(8)).save(savedUsersCaptor.capture());
        List<User> savedUsers = savedUsersCaptor.getAllValues();
        assertTrue(savedUsers.stream().noneMatch(User::isImmutable));
        assertTrue(savedUsers.stream().allMatch(User::isActive));
        assertTrue(savedUsers.stream().noneMatch(User::isMustChangePassword));
        assertTrue(savedUsers.stream().noneMatch(u -> "admin@nero.dev".equals(u.getEmail())));
        assertFalse(existingAdmin.isImmutable());
        assertEquals("$2a$10$existinghash", existingAdmin.getPassword());
    }

    @Test
    void provisionDocuments_ingestsMarkdownExcludingFinalReport_andLeavesDocumentsMutable(@TempDir Path tempDir) throws Exception {
        ReflectionTestUtils.setField(provisioner, "corpusDir", tempDir.toString());

        Files.writeString(tempDir.resolve("FINAL_REPORT.md"), "# Final Report");
        Files.writeString(tempDir.resolve("existing.md"), "# Existing");
        Files.writeString(tempDir.resolve("doc-a.md"), "# Doc A");
        Path subDir = Files.createDirectory(tempDir.resolve("01-product"));
        Files.writeString(subDir.resolve("doc-b.md"), "# Doc B");

        DocumentRecord existingRecord = DocumentRecord.builder()
                .id(UUID.randomUUID())
                .fileName("existing.md")
                .isImmutable(false)
                .build();

        when(documentRepository.findByFileName("existing.md")).thenReturn(Optional.of(existingRecord));
        when(documentRepository.findByFileName("doc-a.md")).thenReturn(Optional.empty());
        when(documentRepository.findByFileName("doc-b.md")).thenReturn(Optional.empty());
        when(documentService.upload(any(MultipartFile.class), isNull(), eq("admin@nero.dev")))
                .thenAnswer(inv -> {
                    MultipartFile file = inv.getArgument(0);
                    return new DocumentSummaryResponse(
                            UUID.randomUUID(),
                            file.getOriginalFilename(),
                            "BACKEND",
                            3,
                            false,
                            Instant.now()
                    );
                });

        provisioner.provisionDocuments();

        ArgumentCaptor<MultipartFile> uploadedFiles = ArgumentCaptor.forClass(MultipartFile.class);
        verify(documentService, times(2)).upload(uploadedFiles.capture(), isNull(), eq("admin@nero.dev"));
        List<String> uploadedNames = uploadedFiles.getAllValues().stream()
                .map(MultipartFile::getOriginalFilename)
                .toList();
        assertEquals(List.of("doc-a.md", "doc-b.md"), uploadedNames);

        verify(documentRepository, never()).save(any());
        verify(documentRepository, never()).saveAndFlush(any());
        assertFalse(existingRecord.isImmutable());
    }
}
