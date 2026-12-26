package com.erstorage.erstorageapi.file;

/** What has to be removed from the storage when a file is deleted. thumbnailKey can be null. */
public record StoredObject(String storageKey, long sizeBytes, String thumbnailKey) {
}
