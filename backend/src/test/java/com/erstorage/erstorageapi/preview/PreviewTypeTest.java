package com.erstorage.erstorageapi.preview;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PreviewTypeTest {

    @Test
    void knowsTheTypeFromTheContentTypeOrTheExtension() {
        assertThat(PreviewType.of("image/png", "a.png")).isEqualTo(PreviewType.IMAGE);
        assertThat(PreviewType.of("application/octet-stream", "photo.JPG")).isEqualTo(PreviewType.IMAGE);
        assertThat(PreviewType.of("application/pdf", "cv")).isEqualTo(PreviewType.PDF);
        assertThat(PreviewType.of("", "readme.md")).isEqualTo(PreviewType.TEXT);
        assertThat(PreviewType.of("application/zip", "a.zip")).isNull();
    }

    @Test
    void svgAndHtmlAreNeverPreviewed() {
        assertThat(PreviewType.of("image/svg+xml", "logo.svg")).isNull();
        assertThat(PreviewType.of("text/html", "page.html")).isNull();
    }

    @Test
    void textIsAlwaysServedAsPlainText() {
        assertThat(PreviewType.TEXT.servedContentType("text/markdown", "a.md")).isEqualTo("text/plain; charset=utf-8");
        assertThat(PreviewType.IMAGE.servedContentType("application/octet-stream", "a.webp")).isEqualTo("image/webp");
    }
}
