package com.erstorage.erstorageapi.file;

import com.erstorage.erstorageapi.preview.PreviewType;

import java.time.Instant;
import java.util.UUID;

public record FileResponse(
        UUID id,
        String name,
        UUID folderId,
        String contentType,
        long sizeBytes,
        PreviewType previewType,
        String thumbnailUrl,
        Instant createdAt,
        Instant updatedAt,
        Instant deletedAt
) {
    /** thumbnailUrl is a temporary link to the file's thumbnail, or null if it has none. */
    public static FileResponse from(FileEntity file, String thumbnailUrl) {
        UUID folderId = file.getFolder() == null ? null : file.getFolder().getId();
        return new FileResponse(
                file.getId(),
                file.getName(),
                folderId,
                file.getContentType(),
                file.getSizeBytes(),
                PreviewType.of(file.getContentType(), file.getName()),
                thumbnailUrl,
                file.getCreatedAt(),
                file.getUpdatedAt(),
                file.getDeletedAt()
        );
    }
}
