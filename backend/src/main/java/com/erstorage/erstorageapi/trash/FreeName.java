package com.erstorage.erstorageapi.trash;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.function.Predicate;

/**
 * Finds a name that isn't taken, for things that come back from the trash to a place where
 * something else now has their name: "notes.txt" becomes "notes (1).txt", then "notes (2).txt"…
 */
final class FreeName {

    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_TRIES = 1000;

    private FreeName() {
    }

    /** keepExtension: true for files, so the number goes before ".txt" and the file still opens the same way. */
    static String find(String name, boolean keepExtension, Predicate<String> taken) {
        if (!taken.test(name)) {
            return name;
        }

        int dot = keepExtension ? name.lastIndexOf('.') : -1;
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";

        for (int number = 1; number <= MAX_TRIES; number++) {
            String suffix = " (" + number + ")" + extension;
            String trimmedBase = base.length() + suffix.length() > MAX_NAME_LENGTH
                    ? base.substring(0, MAX_NAME_LENGTH - suffix.length())
                    : base;
            String candidate = trimmedBase + suffix;
            if (!taken.test(candidate)) {
                return candidate;
            }
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "There is no free name for '" + name + "' there");
    }
}
