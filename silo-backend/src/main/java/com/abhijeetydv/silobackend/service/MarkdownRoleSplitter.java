package com.abhijeetydv.silobackend.service;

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
 * Splits Markdown documents by section headers, then token-chunks each section
 * while preserving RBAC metadata using the document's effective role.
 */
@Component
public class MarkdownRoleSplitter {

    private static final Pattern HEADING =
            Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern OPENING_FENCE =
            Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern CLOSING_FENCE =
            Pattern.compile("^ {0,3}(`{3,}|~{3,})[ \\t]*$");
    private static final java.util.Set<String> EXCLUDED_SECTION_HEADINGS = java.util.Set.of(
            "revision history",
            "related documents"
    );

    private final TokenTextSplitter tokenSplitter = TokenTextSplitter.builder()
            .withChunkSize(500)
            .withMinChunkSizeChars(100)
            .withMinChunkLengthToEmbed(10)
            .withKeepSeparator(true)
            .build();

    public List<Document> split(String markdown, UUID documentId, String fileName, String effectiveRole) {
        if (effectiveRole == null || effectiveRole.isBlank()) {
            throw new IllegalArgumentException("Effective role must not be blank");
        }
        String normalizedEffectiveRole = effectiveRole.trim().toUpperCase(Locale.ROOT);
        List<SectionSlice> slices = parseSlices(markdown, fileName);

        List<Document> result = new ArrayList<>();
        int chunkIndex = 0;

        for (SectionSlice slice : slices) {
            List<Document> splitDocs = tokenSplitter.split(new Document(slice.content()));
            for (Document chunk : splitDocs) {
                String text = chunk.getText();
                if (text == null || text.isBlank()) {
                    continue;
                }
                String enrichedText = withSectionHeading(text, slice.headingLine(), slice.rawHeadingLine());
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("documentId", documentId.toString());
                metadata.put("fileName", fileName);
                metadata.put("sectionTitle", slice.sectionTitle());
                metadata.put("role", normalizedEffectiveRole);
                metadata.put("chunkIndex", chunkIndex++);
                result.add(new Document(enrichedText, metadata));
            }
        }
        return result;
    }

    private String withSectionHeading(String text, String headingLine, String rawHeadingLine) {
        if (headingLine == null || headingLine.isBlank() || text.startsWith(headingLine)) {
            return text;
        }
        if (rawHeadingLine != null && !rawHeadingLine.isBlank() && text.startsWith(rawHeadingLine)) {
            String remainder = text.substring(rawHeadingLine.length());
            if (remainder.isEmpty() || remainder.startsWith("\n") || remainder.startsWith("\r")) {
                return headingLine + remainder;
            }
        }
        return headingLine + "\n" + text;
    }

    private List<SectionSlice> parseSlices(String markdown, String defaultTitle) {
        List<SectionSlice> slices = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        String currentTitle = defaultTitle;
        String currentHeadingLine = null;
        String currentRawHeadingLine = null;
        String[] activeHeadings = new String[6];
        char activeFenceChar = 0;
        int activeFenceLength = 0;
        int excludedSectionLevel = 0;

        for (String line : markdown.split("\\R")) {
            if (activeFenceChar != 0) {
                if (isClosingFence(line, activeFenceChar, activeFenceLength)) {
                    activeFenceChar = 0;
                    activeFenceLength = 0;
                }
                if (excludedSectionLevel == 0) {
                    buffer.append(line).append('\n');
                }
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
                    if (excludedSectionLevel == 0) {
                        buffer.append(line).append('\n');
                    }
                    continue;
                }
            }

            Matcher headingMatcher = HEADING.matcher(line.trim());
            if (headingMatcher.matches()) {
                int level = headingMatcher.group(1).length();
                String headingTitle = headingMatcher.group(2).trim();

                if (excludedSectionLevel != 0) {
                    if (level > excludedSectionLevel) {
                        continue;
                    }
                    excludedSectionLevel = 0;
                }

                if (isExcludedSectionHeading(headingTitle)) {
                    flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRawHeadingLine);
                    excludedSectionLevel = level;
                    continue;
                }

                flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRawHeadingLine);
                currentTitle = headingTitle;
                currentRawHeadingLine = line.trim();
                activeHeadings[level - 1] = currentTitle;
                for (int i = level; i < activeHeadings.length; i++) {
                    activeHeadings[i] = null;
                }
                currentHeadingLine = buildContextHeadingLine(activeHeadings, level, currentRawHeadingLine);
            } else if (excludedSectionLevel != 0) {
                continue;
            }

            buffer.append(line).append('\n');
        }

        flushBuffer(slices, buffer, currentTitle, currentHeadingLine, currentRawHeadingLine);
        return slices;
    }

    private boolean isExcludedSectionHeading(String headingTitle) {
        if (headingTitle == null) {
            return false;
        }
        return EXCLUDED_SECTION_HEADINGS.contains(headingTitle.trim().toLowerCase(Locale.ROOT));
    }

    private String buildContextHeadingLine(String[] activeHeadings, int level, String rawHeadingLine) {
        if (level <= 1) {
            return rawHeadingLine;
        }
        List<String> pathParts = new ArrayList<>();
        for (int i = 1; i < level; i++) {
            if (activeHeadings[i] != null && !activeHeadings[i].isBlank()) {
                pathParts.add(activeHeadings[i]);
            }
        }
        // Only fall back to H1 if no H2+ ancestor exists and there is a deeper jump (e.g., H1 -> H3).
        if (pathParts.size() == 1 && level >= 3 && activeHeadings[0] != null && !activeHeadings[0].isBlank()) {
            pathParts.add(0, activeHeadings[0]);
        }
        if (pathParts.size() <= 1) {
            return rawHeadingLine;
        }
        return "#".repeat(level) + " " + String.join(" > ", pathParts);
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
            List<SectionSlice> slices,
            StringBuilder buffer,
            String title,
            String headingLine,
            String rawHeadingLine) {
        boolean hasBody = hasBodyContent(buffer);
        String text = buffer.toString().trim();
        buffer.setLength(0);
        if (!text.isEmpty() && hasBody) {
            slices.add(new SectionSlice(title, headingLine, rawHeadingLine, text));
        }
    }

    private record SectionSlice(
            String sectionTitle, String headingLine, String rawHeadingLine, String content) {}
}
