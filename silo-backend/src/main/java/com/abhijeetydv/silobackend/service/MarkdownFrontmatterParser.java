package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.Role;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Parses and strips optional YAML frontmatter from Markdown documents,
 * resolving the document's effective least-privilege {@link Role}.
 */
@Component
public class MarkdownFrontmatterParser {

    private static final Pattern OPENING_DELIMITER = Pattern.compile("^---[ \\t]*\\r?\\n(.*)$", Pattern.DOTALL);
    private static final Pattern CLOSING_DELIMITER = Pattern.compile("^(?:---|\\.\\.\\.)[ \\t]*\\r?$", Pattern.MULTILINE);
    private static final Pattern BARE_OPENING_EOF = Pattern.compile("^---[ \\t]*$");

    public record ParsedFrontmatter(
            String bodyMarkdown,
            Role effectiveRole,
            String externalDocumentId,
            String title,
            String classification,
            List<String> allowedRoles,
            String tenantId
    ) {}

    /**
     * Parses leading YAML frontmatter if present.
     *
     * @return {@link Optional#empty()} when the Markdown does not start with {@code ---}
     * @throws ResponseStatusException with {@code 400 BAD_REQUEST} if frontmatter is unclosed, malformed,
     *                                 or contains missing/unsupported classification or role values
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

        String classification = requireNonBlankString(rawMap.get("classification"), "classification");
        String normalizedClassification = classification.toUpperCase(Locale.ROOT);
        Role classificationRole = mapClassificationToRole(normalizedClassification);

        Role effectiveRole = classificationRole;
        List<String> allowedRoles = List.of();
        if (rawMap.containsKey("allowed_roles")) {
            List<Role> parsedRoles = parseAllowedRoles(rawMap.get("allowed_roles"));
            allowedRoles = parsedRoles.stream().map(Role::name).toList();
            Role allowedRolesMinRole = minRole(parsedRoles);
            if (allowedRolesMinRole.canAccess(effectiveRole)) {
                effectiveRole = allowedRolesMinRole;
            }
        }

        String externalDocumentId = optionalTrimmedString(rawMap.get("document_id"), "document_id");
        String title = optionalTrimmedString(rawMap.get("title"), "title");
        String tenantId = optionalTrimmedString(rawMap.get("tenant_id"), "tenant_id");

        return Optional.of(new ParsedFrontmatter(
                bodyMarkdown,
                effectiveRole,
                externalDocumentId,
                title,
                normalizedClassification,
                allowedRoles,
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

    private Role mapClassificationToRole(String classification) {
        return switch (classification) {
            case "INTERNAL" -> Role.INTERN;
            case "CONFIDENTIAL" -> Role.BACKEND;
            case "RESTRICTED" -> Role.ADMIN;
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported YAML classification: " + classification
            );
        };
    }

    private List<Role> parseAllowedRoles(Object rawAllowedRoles) {
        if (!(rawAllowedRoles instanceof Collection<?> collection) || collection.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "YAML allowed_roles must be a non-empty list");
        }
        Set<Role> parsedRoles = EnumSet.noneOf(Role.class);
        for (Object item : collection) {
            String token = requireNonBlankString(item, "allowed_roles entry").toUpperCase(Locale.ROOT);
            try {
                parsedRoles.add(Role.valueOf(token));
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported role in allowed_roles: " + token);
            }
        }
        Role minRole = minRole(parsedRoles);
        Set<Role> expectedHierarchicalSet = EnumSet.allOf(Role.class).stream()
                .filter(candidate -> candidate.canAccess(minRole))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Role.class)));
        if (!parsedRoles.equals(expectedHierarchicalSet)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Non-hierarchical YAML allowed_roles; must include all roles at or above " + minRole
            );
        }
        return List.copyOf(parsedRoles);
    }

    private Role minRole(Collection<Role> roles) {
        Role minRole = Role.ADMIN;
        for (Role role : roles) {
            if (minRole.canAccess(role)) {
                minRole = role;
            }
        }
        return minRole;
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
