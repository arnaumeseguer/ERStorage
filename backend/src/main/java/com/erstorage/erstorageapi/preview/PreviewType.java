package com.erstorage.erstorageapi.preview;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The kinds of file that ERStorage can show in the browser instead of downloading them.
 */
public enum PreviewType {
    IMAGE,
    PDF,
    TEXT;

    // SVG is left out on purpose: it can contain scripts.
    private static final Map<String, String> IMAGE_EXTENSIONS = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "gif", "image/gif",
            "webp", "image/webp",
            "bmp", "image/bmp"
    );
    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "md", "csv", "log", "json");
    private static final String TEXT_CONTENT_TYPE = "text/plain; charset=utf-8";

    /**
     * Returns how a file can be previewed, or null if it can't. The browser doesn't always send the
     * right content type, so the extension is checked too.
     */
    public static PreviewType of(String contentType, String fileName) {
        String type = baseType(contentType);
        String extension = extensionOf(fileName);

        if (IMAGE_EXTENSIONS.containsValue(type) || IMAGE_EXTENSIONS.containsKey(extension)) {
            return IMAGE;
        }
        if (type.equals("application/pdf") || extension.equals("pdf")) {
            return PDF;
        }
        if (type.equals("text/plain") || type.equals("text/markdown") || TEXT_EXTENSIONS.contains(extension)) {
            return TEXT;
        }
        return null;
    }

    /**
     * The content type the storage should answer with when the file is opened in the browser.
     * Text is always sent as plain text, so an HTML page renamed to .txt is never run.
     */
    public String servedContentType(String contentType, String fileName) {
        return switch (this) {
            case IMAGE -> {
                String type = baseType(contentType);
                yield IMAGE_EXTENSIONS.containsValue(type)
                        ? type
                        : IMAGE_EXTENSIONS.getOrDefault(extensionOf(fileName), "application/octet-stream");
            }
            case PDF -> "application/pdf";
            case TEXT -> TEXT_CONTENT_TYPE;
        };
    }

    /** Images and PDFs get a small picture in the file list; text files don't. */
    public boolean hasThumbnail() {
        return this != TEXT;
    }

    private static String baseType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int parameters = contentType.indexOf(';');
        String type = parameters == -1 ? contentType : contentType.substring(0, parameters);
        return type.trim().toLowerCase(Locale.ROOT);
    }

    private static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot == -1 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
