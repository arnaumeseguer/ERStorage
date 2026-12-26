package com.erstorage.erstorageapi.file;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FileRepository extends JpaRepository<FileEntity, UUID> {

    Optional<FileEntity> findByIdAndOwnerId(UUID id, UUID ownerId);

    // ---------- files in use (not in the trash) ----------

    List<FileEntity> findByOwnerIdAndFolderIsNullAndDeletedAtIsNullOrderByNameAsc(UUID ownerId);

    List<FileEntity> findByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByNameAsc(UUID ownerId, UUID folderId);

    boolean existsByOwnerIdAndFolderIsNullAndNameAndDeletedAtIsNull(UUID ownerId, String name);

    boolean existsByOwnerIdAndFolderIdAndNameAndDeletedAtIsNull(UUID ownerId, UUID folderId, String name);

    // ---------- trash ----------

    List<FileEntity> findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID ownerId);

    /** Files of every user that were moved to the trash before the given moment. */
    List<FileEntity> findByDeletedAtBefore(Instant cutoff);

    // ---------- removing for good ----------

    @Query("""
            select new com.erstorage.erstorageapi.file.StoredObject(f.storageKey, f.sizeBytes, f.thumbnailKey)
              from FileEntity f
             where f.ownerId = :ownerId
               and f.folder.id in :folderIds
            """)
    List<StoredObject> findStoredObjectsInFolders(@Param("ownerId") UUID ownerId,
                                                  @Param("folderIds") Collection<UUID> folderIds);

    @Query("select f.storageKey from FileEntity f where f.ownerId in :ownerIds")
    List<String> findStorageKeysByOwnerIds(@Param("ownerIds") Collection<UUID> ownerIds);

    @Query("select f.thumbnailKey from FileEntity f where f.ownerId in :ownerIds and f.thumbnailKey is not null")
    List<String> findThumbnailKeysByOwnerIds(@Param("ownerIds") Collection<UUID> ownerIds);

}