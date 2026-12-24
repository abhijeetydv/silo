package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.model.Role;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits Markdown documents by section headers and inline {@code <!-- role: X -->} markers,
 * then token-chunks each section while preserving RBAC metadata.
 */
@Component
public class MarkdownRoleSplitter {

    private static final Pattern ROLE_MARKER =
            Pattern.compile("<!--\\s*role:\\s*(INTERN|BACKEND|ADMIN)\\s*-->", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEADING =
            Pattern.compile("^#{1,6}\\s+(.+)$");
    private static final Pattern OPENING_FENCE =
            Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern CLOSING_FENCE =
            Pattern.compile("^ {0,3}(`{3,}|~{3,})[ \\t]*$");

    private final TokenTextSplitter tokenSplitter = TokenTextSplitter.builder()
            .withChunkSize(500)
            .withMinChunkSizeChars(100)
            .withMinChunkLengthToEmbed(10)
            .withKeepSeparator(true)
            .build();

    public List<Document> split(String markdown, UUID documentId, String fileName, Role defaultRole) {
        Role fallbackRole = defaultRole != null ? defaultRole : Role.ADMIN;
        List<SectionSlice> slices = parseSlices(markdown, fileName, fallbackRole);

        List<Document> result = new ArrayList<>();
        int chunkIndex = 0;

        for (SectionSlice slice : slices) {
            List<Document> splitDocs = tokenSplitter.split(new Document(slice.content()));
            for (Document chunk : splitDocs) {
                String text = chunk.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                String enrichedText = withSectionHeading(text, slice.headingLine());
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("documentId", documentId.toString());
                metadata.put("fileName", fileName);
                metadata.put("sectionTitle", slice.sectionTitle());
                metadata.put("role", slice.role().name());
                metadata.put("chunkIndex", chunkIndex++);
                result.add(new Document(enrichedText, metadata));
            }
        }
        return result;
    }

    private String withSectionHeading(String text, String headingLine) {
        if (headingLine == null || headingLine.isBlank() || text.startsWith(headingLine)) {
            return text;
        }
        return headingLine + "\n" + text;
    }

    private List<SectionSlice> parseSlices(String markdown, String defaultTitle, Role fallbackRole) {
        List<SectionSlice> slices = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        Role currentRole = fallbackRole;
        String currentTitle = defaultTitle;
        String currentHeadingLine = null;
        boolean pendingRoleForNextHeading = false;
        char activeFenceChar = 0;
        int activeFenceLength = 0;

        for (String line : markdown.split("\\R")) {
            if (activeFenceChar != 0) {
                if (isClosingFence(line, activeFenceChar, activeFenceLength)) {
                    activeFenceChar = 0;
                    activeFenceLength = 0;
                }
                buffer.append(line).append('\n');
                continue;
            }

            Matcher openingFence = OPENING_FENCE.matcher(line);
            if (openingFence.matches()) {
                String fence = openingFence.group(1);
                String info = openingFence.group(2);
                char fenceChar = fence.charAt(0);
                // CommonMark: backtick info strings cannot contain backticks.
                if (fenceChar != '`' || info.indexOf('`') < 0) {
                    activeFenceChar = fenceChar;
                    activeFenceLength = fence.length();
                    buffer.append(line).append('\n');
                    continue;
                }
            }

            Matcher roleMatcher = ROLE_MARKER.matcher(line);
            if (roleMatcher.find()) {
                Role markerRole = Role.valueOf(roleMatcher.group(1).toUpperCase(Locale.ROOT));
                if (hasBodyContent(buffer)) {
                    flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRole);
                    // After flushing the previous section, this marker applies to the upcoming heading/content.
                    pendingRoleForNextHeading = true;
                } else {
                    // Empty buffer means marker precedes the next heading; heading-only buffer means it applies to that heading.
                    pendingRoleForNextHeading = buffer.toString().trim().isEmpty();
                }
                currentRole = markerRole;
                continue;
            }

            Matcher headingMatcher = HEADING.matcher(line.trim());
            if (headingMatcher.matches()) {
                flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRole);
                currentTitle = headingMatcher.group(1).trim();
                currentHeadingLine = line.trim();
                if (pendingRoleForNextHeading) {
                    pendingRoleForNextHeading = false;
                } else {
                    currentRole = fallbackRole;
                }
            }

            buffer.append(line).append('\n');
        }

        flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRole);
        return slices;
    }

    private boolean isClosingFence(String line, char activeFenceChar, int activeFenceLength) {
        Matcher closingFence = CLOSING_FENCE.matcher(line);
        if (!closingFence.matches()) {
            return false;
        }
        String fence = closingFence.group(1);
        return fence.charAt(0) == activeFenceChar && fence.length() >= activeFenceLength;
    }

    private boolean hasBodyContent(StringBuilder buffer) {
        for (String line : buffer.toString().split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !HEADING.matcher(trimmed).matches()) {
                return true;
            }
        }
        return false;
    }

    private void flushBuffer(
            List<SectionSlice> slices, StringBuilder buffer, String title, String headingLine, Role role) {
        boolean hasBody = hasBodyContent(buffer);
        String text = buffer.toString().trim();
        buffer.setLength(0);
        if (!text.isEmpty() && hasBody) {
            slices.add(new SectionSlice(title, headingLine, role, text));
        }
    }

    private record SectionSlice(String sectionTitle, String headingLine, Role role, String content) {}
}
