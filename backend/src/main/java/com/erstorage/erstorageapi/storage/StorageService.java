package com.erstorage.erstorageapi.storage;

import java.io.InputStream;
import java.time.Duration;
import java.util.Collection;

public interface StorageService {

    void store(String key, InputStream content, long size, String contentType);

    void delete(String key);

    void deleteAll(Collection<String> keys);

    String createDownloadUrl(String key, String fileName, Duration validFor);

    /**
     * A temporary link that opens the object in the browser (inline) instead of downloading it.
     * fileName can be null; if given, the browser uses it as the title and when saving the file.
     */
    String createViewUrl(String key, String fileName, String contentType, Duration validFor);
}
