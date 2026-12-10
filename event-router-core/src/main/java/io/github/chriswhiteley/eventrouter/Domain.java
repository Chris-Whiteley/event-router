package io.github.chriswhiteley.eventrouter;

import java.util.Objects;

/** A case-sensitive, dot-separated routing domain. The top-level segment is application-defined, for example commerce. */
public record Domain(String value) {
    public Domain {
        Objects.requireNonNull(value, "domain");
        if (!value.matches("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*")) {
            throw new IllegalArgumentException("Invalid domain: " + value);
        }
    }

    /** Whether candidate is this domain or one of its descendants. */
    public boolean contains(Domain candidate) {
        Objects.requireNonNull(candidate, "candidate");
        return candidate.equals(this) || candidate.value.startsWith(value + ".");
    }

    /** Symmetric branch relationship used by generic Event Router delivery. */
    public boolean isInSameBranch(Domain candidate) {
        Objects.requireNonNull(candidate, "candidate");
        return contains(candidate) || candidate.contains(this);
    }

    /**
     * Compatibility boundary for existing string-based configuration and messages.
     * Preserves legacy matching, including false for null/blank values. New typed
     * callers should construct Domain to obtain name validation.
     */
    public static boolean stringsInSameBranch(String first, String second) {
        if (first == null || first.isBlank() || second == null || second.isBlank()) return false;
        return first.equals(second) || first.startsWith(second + ".") || second.startsWith(first + ".");
    }
}
