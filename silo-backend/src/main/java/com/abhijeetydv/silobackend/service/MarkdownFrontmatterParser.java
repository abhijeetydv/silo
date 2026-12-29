package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.RoleEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and strips optional YAML frontmatter from Markdown documents,
 * resolving optional DB-validated {@code access_role} and descriptive metadata.
 */
@Component
@RequiredArgsConstructor
public class MarkdownFrontmatterParser {

    private static final Pattern OPENING_DELIMITER = Pattern.compile("^---[ \\t]*\\r?\\n(.*)$", Pattern.DOTALL);
    private static final Pattern CLOSING_DELIMITER = Pattern.compile("^(?:---|\\.\\.\\.)[ \\t]*\\r?$", Pattern.MULTILINE);
    private static final Pattern BARE_OPENING_EOF = Pattern.compile("^---[ \\t]*$");

    private final RoleHierarchyService roleHierarchyService;

    public record ParsedFrontmatter(
            String bodyMarkdown,
            String accessRole,
            String externalDocumentId,
            String title,
            String tenantId
    ) {}

    /**
     * Parses leading YAML frontmatter if present.
     *
     * @return {@link Optional#empty()} when the Markdown does not start with {@code ---}
     * @throws ResponseStatusException with {@code 400 BAD_REQUEST} if frontmatter is unclosed, malformed,
     *                                 contains unsupported {@code allowed_roles}, or has invalid field types/roles,
     *                                 or {@code 409 CONFLICT} if the referenced {@code access_role} is inactive
     */
    public Optional<ParsedFrontmatter> parse(String rawMarkdown) {
        if (rawMarkdown == null || rawMarkdown.isEmpty()) {
            return Optional.empty();
        }

        String normalized = rawMarkdown.startsWith("\uFEFF") ? rawMarkdown.substring(1) : rawMarkdown;
        if (BARE_OPENING_EOF.matcher(normalized).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unclosed YAML frontmatter");
        }

        Matcher openMatcher = OPENING_DELIMITER.matcher(normalized);
        if (!openMatcher.matches()) {
            return Optional.empty();
        }

        String remainder = openMatcher.group(1);
        Matcher closeMatcher = CLOSING_DELIMITER.matcher(remainder);
        if (!closeMatcher.find()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unclosed YAML frontmatter");
        }

        String yamlBlock = remainder.substring(0, closeMatcher.start());
        int bodyStart = closeMatcher.end();
        if (bodyStart < remainder.length() && remainder.charAt(bodyStart) == '\r') {
            bodyStart++;
        }
        if (bodyStart < remainder.length() && remainder.charAt(bodyStart) == '\n') {
            bodyStart++;
        }
        String bodyMarkdown = remainder.substring(bodyStart);

        Map<?, ?> rawMap = parseYamlMap(yamlBlock);

        if (rawMap.containsKey("allowed_roles")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "YAML allowed_roles is not supported; use access_role"
            );
        }

        String accessRole = null;
        if (rawMap.containsKey("access_role")) {
            String rawAccessRole = requireNonBlankString(rawMap.get("access_role"), "access_role");
            RoleEntity role = roleHierarchyService.requireActiveRole(rawAccessRole);
            accessRole = role.getName();
        }

        String externalDocumentId = optionalTrimmedString(rawMap.get("document_id"), "document_id");
        String title = optionalTrimmedString(rawMap.get("title"), "title");
        String tenantId = optionalTrimmedString(rawMap.get("tenant_id"), "tenant_id");

        return Optional.of(new ParsedFrontmatter(
                bodyMarkdown,
                accessRole,
                externalDocumentId,
                title,
                tenantId
        ));
    }

    private Map<?, ?> parseYamlMap(String yamlBlock) {
        if (yamlBlock.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty YAML frontmatter");
        }
        try {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(yamlBlock);
            if (!(loaded instanceof Map<?, ?> map) || map.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed YAML frontmatter");
            }
            return map;
        } catch (YAMLException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed YAML frontmatter: " + ex.getMessage());
        }
    }

    private String requireNonBlankString(Object value, String fieldName) {
        String text = optionalTrimmedString(value, fieldName);
        if (text == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing or blank YAML field: " + fieldName);
        }
        return text;
    }

    private String optionalTrimmedString(Object value, String fieldName) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String str)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "YAML field must be a string: " + fieldName);
        }
        String text = str.trim();
        return text.isEmpty() ? null : text;
    }
}
