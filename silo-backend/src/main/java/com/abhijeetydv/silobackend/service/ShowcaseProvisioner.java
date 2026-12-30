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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Opt-in, idempotent provisioner for the Nero showcase dataset
 * (roles, DAG hierarchy edges, showcase accounts, and Markdown corpus documents).
 *
 * <p>Disabled by default; runs on startup only when
 * {@code silo.showcase.provision.enabled=true}. All provisioned resources are created
 * as mutable ({@code is_immutable=false}); immutability is assigned separately via
 * targeted SQL after verification.
 */
@Component
@ConditionalOnProperty(name = "silo.showcase.provision.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class ShowcaseProvisioner implements ApplicationRunner {

    private static final String ADMIN_EMAIL = "admin@nero.dev";
    private static final String SKIPPED_REPORT_FILE = "FINAL_REPORT.md";
    private static final long PACE_DELAY_MS = 2_000L;
    private static final long RATE_LIMIT_BACKOFF_MS = 65_000L;
    private static final int MAX_UPLOAD_ATTEMPTS = 4;

    private record RoleSpec(String name, String displayName, boolean isAdmin) {
    }

    private record EdgeSpec(String parent, String child) {
    }

    private static final List<RoleSpec> NERO_ROLES = List.of(
            new RoleSpec("INTERN", "Intern", false),
            new RoleSpec("BACKEND", "Backend", false),
            new RoleSpec("FRONTEND", "Frontend", false),
            new RoleSpec("ENGINEERING", "Engineering", false),
            new RoleSpec("PRODUCT", "Product", false),
            new RoleSpec("SUPPORT", "Support", false),
            new RoleSpec("DEVOPS", "DevOps", false),
            new RoleSpec("SECURITY", "Security", false),
            new RoleSpec("ADMIN", "Administrator", true)
    );

    private static final List<EdgeSpec> NERO_EDGES = List.of(
            new EdgeSpec("ADMIN", "ENGINEERING"),
            new EdgeSpec("ADMIN", "PRODUCT"),
            new EdgeSpec("ADMIN", "SUPPORT"),
            new EdgeSpec("ENGINEERING", "BACKEND"),
            new EdgeSpec("ENGINEERING", "FRONTEND"),
            new EdgeSpec("ENGINEERING", "DEVOPS"),
            new EdgeSpec("ENGINEERING", "SECURITY"),
            new EdgeSpec("BACKEND", "INTERN"),
            new EdgeSpec("FRONTEND", "INTERN"),
            new EdgeSpec("DEVOPS", "INTERN"),
            new EdgeSpec("SECURITY", "INTERN"),
            new EdgeSpec("PRODUCT", "INTERN"),
            new EdgeSpec("SUPPORT", "INTERN")
    );

    private final RoleRepository roleRepository;
    private final RoleHierarchyRepository roleHierarchyRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DocumentRepository documentRepository;
    private final DocumentService documentService;
    private final TransactionTemplate transactionTemplate;

    @Value("${silo.showcase.corpus-dir:../demo-corpus/nero}")
    private String corpusDir;

    @Value("${silo.showcase.default-password:}")
    private String defaultPassword;

    @Value("${silo.showcase.provision-docs:true}")
    private boolean provisionDocs;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        log.info("Starting Nero showcase provisioning (provisionDocs={})", provisionDocs);
        provisionRolesAndHierarchy();
        provisionAccounts();
        if (provisionDocs) {
            provisionDocuments();
        }
        log.info("Completed Nero showcase provisioning");
    }

    /**
     * Ensures all 9 Nero roles and 13 DAG hierarchy edges exist.
     */
    public void provisionRolesAndHierarchy() {
        transactionTemplate.executeWithoutResult(status -> {
            Map<String, RoleEntity> rolesByName = new LinkedHashMap<>();
            for (RoleSpec spec : NERO_ROLES) {
                RoleEntity role = roleRepository.findByNameIgnoreCase(spec.name())
                        .orElseGet(() -> {
                            RoleEntity created = RoleEntity.builder()
                                    .name(spec.name())
                                    .displayName(spec.displayName())
                                    .active(true)
                                    .isAdmin(spec.isAdmin())
                                    .build();
                            return roleRepository.save(created);
                        });
                rolesByName.put(spec.name(), role);
            }

            for (EdgeSpec edgeSpec : NERO_EDGES) {
                RoleEntity parent = rolesByName.get(edgeSpec.parent());
                RoleEntity child = rolesByName.get(edgeSpec.child());
                RoleHierarchyEdgeId edgeId = new RoleHierarchyEdgeId(parent.getId(), child.getId());

                if (roleHierarchyRepository.findById(edgeId).isEmpty()) {
                    RoleHierarchyEdge created = RoleHierarchyEdge.builder()
                            .id(edgeId)
                            .parentRole(parent)
                            .childRole(child)
                            .build();
                    roleHierarchyRepository.save(created);
                }
            }
        });
        roleHierarchyService.clearCache();
    }

    /**
     * Ensures all 9 designated Nero showcase accounts exist.
     * Existing accounts and their passwords are never overwritten or reset.
     */
    public void provisionAccounts() {
        transactionTemplate.executeWithoutResult(status -> {
            String encodedPassword = null;

            for (RoleSpec spec : NERO_ROLES) {
                String email = spec.name().toLowerCase(Locale.ROOT) + "@nero.dev";
                if (userRepository.findByEmail(email).isPresent()) {
                    continue;
                }

                if (encodedPassword == null) {
                    validateDefaultPassword();
                    encodedPassword = passwordEncoder.encode(defaultPassword);
                }

                RoleEntity role = roleRepository.findByNameIgnoreCase(spec.name())
                        .orElseThrow(() -> new IllegalStateException(
                                "Required Nero role missing before account provisioning: " + spec.name()));

                User created = User.builder()
                        .name("Nero " + spec.displayName())
                        .email(email)
                        .password(encodedPassword)
                        .role(role)
                        .active(true)
                        .mustChangePassword(false)
                        .build();
                userRepository.save(created);
                log.info("Provisioned showcase account {} with role {}", email, spec.name());
            }
        });
    }

    /**
     * Walks the configured Nero corpus directory and ingests any missing Markdown documents
     * (excluding {@code FINAL_REPORT.md}).
     */
    public void provisionDocuments() throws IOException {
        Path root = Path.of(corpusDir).normalize();
        if (!Files.isDirectory(root)) {
            throw new IllegalStateException("Showcase corpus directory not found: " + root.toAbsolutePath());
        }

        List<Path> markdownFiles;
        try (Stream<Path> walk = Files.walk(root)) {
            markdownFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".md"))
                    .filter(p -> !SKIPPED_REPORT_FILE.equalsIgnoreCase(p.getFileName().toString()))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        }

        boolean uploadedAny = false;
        for (Path filePath : markdownFiles) {
            String fileName = filePath.getFileName().toString();
            if (documentRepository.findByFileName(fileName).isPresent()) {
                continue;
            }

            if (uploadedAny) {
                sleepQuietly(PACE_DELAY_MS, "Interrupted while pacing showcase document uploads");
            }

            byte[] bytes = Files.readAllBytes(filePath);
            MultipartFile multipartFile = new InMemoryMarkdownMultipartFile(fileName, bytes);
            DocumentSummaryResponse summary = uploadWithRateLimitRetry(multipartFile, fileName);
            uploadedAny = true;
            log.info("Provisioned showcase document {} (role={}, chunks={})",
                    fileName, summary.defaultRole(), summary.chunkCount());
        }
    }

    private void validateDefaultPassword() {
        if (defaultPassword == null || defaultPassword.isBlank()) {
            throw new IllegalStateException(
                    "silo.showcase.default-password must be configured when provisioning missing showcase accounts");
        }
        PasswordPolicy.validate(defaultPassword);
    }

    private DocumentSummaryResponse uploadWithRateLimitRetry(MultipartFile file, String fileName) {
        for (int attempt = 1; attempt <= MAX_UPLOAD_ATTEMPTS; attempt++) {
            try {
                return documentService.upload(file, null, ADMIN_EMAIL);
            } catch (RuntimeException ex) {
                if (!isRateLimited(ex) || attempt == MAX_UPLOAD_ATTEMPTS) {
                    throw ex;
                }
                log.warn("Rate limited (429) uploading {}; sleeping {}s before retry {}/{}",
                        fileName, RATE_LIMIT_BACKOFF_MS / 1000, attempt + 1, MAX_UPLOAD_ATTEMPTS);
                sleepQuietly(RATE_LIMIT_BACKOFF_MS, "Interrupted during showcase upload rate-limit backoff");
            }
        }
        throw new IllegalStateException("Exhausted upload attempts for " + fileName);
    }

    private static boolean isRateLimited(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            String msg = current.getMessage();
            if (msg != null && (msg.contains("429") || msg.contains("RESOURCE_EXHAUSTED"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static void sleepQuietly(long millis, String interruptMessage) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruptMessage, ie);
        }
    }

    private static final class InMemoryMarkdownMultipartFile implements MultipartFile {

        private final String fileName;
        private final byte[] content;

        private InMemoryMarkdownMultipartFile(String fileName, byte[] content) {
            this.fileName = fileName;
            this.content = content;
        }

        @Override
        public String getName() {
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            return fileName;
        }

        @Override
        public String getContentType() {
            return "text/markdown";
        }

        @Override
        public boolean isEmpty() {
            return content.length == 0;
        }

        @Override
        public long getSize() {
            return content.length;
        }

        @Override
        public byte[] getBytes() {
            return content.clone();
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(content);
        }

        @Override
        public void transferTo(File dest) throws IOException {
            Files.write(dest.toPath(), content);
        }

        @Override
        public void transferTo(Path dest) throws IOException {
            Files.write(dest, content);
        }
    }
}
