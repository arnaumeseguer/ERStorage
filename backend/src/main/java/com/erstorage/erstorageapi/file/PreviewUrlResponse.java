package com.erstorage.erstorageapi.file;

import com.erstorage.erstorageapi.preview.PreviewType;

public record PreviewUrlResponse(String url, PreviewType type, long expiresInSeconds) {
}
