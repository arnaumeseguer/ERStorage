package com.erstorage.erstorageapi.folder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FolderRepository extends JpaRepository<Folder, UUID> {

    Optional<Folder> findByIdAndOwnerId(UUID id, UUID ownerID);

    // ---------- folders in use (not in the trash) ----------

    List<Folder> findByOwnerIdAndParentIsNullAndDeletedAtIsNullOrderByNameAsc(UUID ownerID);

    List<Folder> findByOwnerIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(UUID ownerID, UUID parentID);

    boolean existsByOwnerIdAndParentIsNullAndNameAndDeletedAtIsNull(UUID ownerId, String name);

    boolean existsByOwnerIdAndParentIdAndNameAndDeletedAtIsNull(UUID ownerId, UUID parentId, String name);

    // ---------- trash ----------

    List<Folder> findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(UUID ownerId);

    /** Folders of every user that were moved to the trash before the given moment. */
    List<Folder> findByDeletedAtBefore(Instant cutoff);

    /**
     * The folder and every folder inside it, at any depth, in a single query.
     * WITH RECURSIVE starts with the folder and keeps adding the children of what it has found.
     */
    @Query(value = """
            WITH RECURSIVE tree AS (
                SELECT id FROM folders WHERE id = :rootId AND owner_id = :ownerId
                UNION ALL
                SELECT child.id FROM folders child JOIN tree ON child.parent_id = tree.id
            )
            SELECT id FROM tree
            """, nativeQuery = true)
    List<UUID> findSubtreeIds(@Param("ownerId") UUID ownerId, @Param("rootId") UUID rootId);
}
