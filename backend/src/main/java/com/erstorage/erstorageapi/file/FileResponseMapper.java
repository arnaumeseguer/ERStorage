package com.erstorage.erstorageapi.file;

import com.erstorage.erstorageapi.storage.StorageService;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Turns a FileEntity into the FileResponse the API sends, with a fresh link to its thumbnail.
 */
@Component
public class FileResponseMapper {

    private static final Duration THUMBNAIL_LINK_VALIDITY = Duration.ofHours(1);
    private static final String THUMBNAIL_CONTENT_TYPE = "image/jpeg";

    private final StorageService storageService;

    public FileResponseMapper(StorageService storageService) {
        this.storageService = storageService;
    }

    public FileResponse toResponse(FileEntity file) {
        String thumbnailUrl = file.getThumbnailKey() == null
                ? null
                : storageService.createViewUrl(file.getThumbnailKey(), null, THUMBNAIL_CONTENT_TYPE,
                        THUMBNAIL_LINK_VALIDITY);
        return FileResponse.from(file, thumbnailUrl);
    }
}
