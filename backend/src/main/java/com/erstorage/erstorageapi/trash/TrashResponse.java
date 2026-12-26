package com.erstorage.erstorageapi.trash;

import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.folder.FolderResponse;

import java.util.List;

/** Everything in the user's trash, newest first. Each item is deleted retentionDays after its deletedAt. */
public record TrashResponse(
        List<FolderResponse> folders,
        List<FileResponse> files,
        long retentionDays
) {
}
