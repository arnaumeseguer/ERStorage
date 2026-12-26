package com.erstorage.erstorageapi.trash;

import com.erstorage.erstorageapi.file.FileEntity;
import com.erstorage.erstorageapi.file.FileRepository;
import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.file.FileResponseMapper;
import com.erstorage.erstorageapi.file.StoredObject;
import com.erstorage.erstorageapi.folder.Folder;
import com.erstorage.erstorageapi.folder.FolderRepository;
import com.erstorage.erstorageapi.folder.FolderResponse;
import com.erstorage.erstorageapi.storage.StorageService;
import com.erstorage.erstorageapi.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The trash: what is in it, getting things back, and deleting them for good
 * (by hand, or by itself when they have been there longer than the retention).
 */
@Service
public class TrashService {

    private final FolderRepository folderRepository;
    private final FileRepository fileRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final FileResponseMapper fileResponses;
    private final TrashProperties trash;

    public TrashService(FolderRepository folderRepository, FileRepository fileRepository,
                        UserRepository userRepository, StorageService storageService,
                        FileResponseMapper fileResponses, TrashProperties trash) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
        this.fileResponses = fileResponses;
        this.trash = trash;
    }

    // ---------- reading ----------

    @Transactional(readOnly = true)
    public TrashResponse list(UUID ownerId) {
        List<FolderResponse> folders = folderRepository
                .findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(ownerId)
                .stream()
                .map(FolderResponse::from)
                .toList();

        List<FileResponse> files = fileRepository
                .findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(ownerId)
                .stream()
                .map(fileResponses::toResponse)
                .toList();

        return new TrashResponse(folders, files, trash.retention().toDays());
    }

    // ---------- restoring ----------

    /**
     * Puts the file back where it was. If that folder is in the trash too, it goes to My files instead,
     * and if its name is taken there now, it gets a number: "notes (1).txt".
     */
    @Transactional
    public FileResponse restoreFile(UUID ownerId, UUID fileId) {
        FileEntity file = findTrashedFile(ownerId, fileId);
        Folder destination = file.getFolder() != null && file.getFolder().isInTrash() ? null : file.getFolder();

        String name = FreeName.find(file.getName(), true, candidate -> destination == null
                ? fileRepository.existsByOwnerIdAndFolderIsNullAndNameAndDeletedAtIsNull(ownerId, candidate)
                : fileRepository.existsByOwnerIdAndFolderIdAndNameAndDeletedAtIsNull(ownerId, destination.getId(), candidate));

        file.restore(destination, name);
        return fileResponses.toResponse(file);
    }

    /** Puts the folder back, with everything inside, following the same rules as restoreFile. */
    @Transactional
    public FolderResponse restoreFolder(UUID ownerId, UUID folderId) {
        Folder folder = findTrashedFolder(ownerId, folderId);
        Folder parent = folder.getParent();
        Folder destination = parent != null && parent.isInTrash() ? null : parent;

        String name = FreeName.find(folder.getName(), false, candidate -> destination == null
                ? folderRepository.existsByOwnerIdAndParentIsNullAndNameAndDeletedAtIsNull(ownerId, candidate)
                : folderRepository.existsByOwnerIdAndParentIdAndNameAndDeletedAtIsNull(ownerId, destination.getId(), candidate));

        folder.restore(destination, name);
        return FolderResponse.from(folder);
    }

    // ---------- deleting for good ----------

    @Transactional
    public void deleteFile(UUID ownerId, UUID fileId) {
        purge(ownerId, List.of(), List.of(findTrashedFile(ownerId, fileId)));
    }

    @Transactional
    public void deleteFolder(UUID ownerId, UUID folderId) {
        purge(ownerId, List.of(findTrashedFolder(ownerId, folderId)), List.of());
    }

    @Transactional
    public void empty(UUID ownerId) {
        purge(ownerId,
                folderRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(ownerId),
                fileRepository.findByOwnerIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(ownerId));
    }

    /** Deletes what has been in anyone's trash for longer than the retention. Returns how many items. */
    @Transactional
    public int purgeExpired() {
        Instant cutoff = Instant.now().minus(trash.retention());
        Map<UUID, List<Folder>> foldersByOwner = new HashMap<>();
        Map<UUID, List<FileEntity>> filesByOwner = new HashMap<>();

        List<Folder> folders = folderRepository.findByDeletedAtBefore(cutoff);
        List<FileEntity> files = fileRepository.findByDeletedAtBefore(cutoff);
        folders.forEach(folder -> foldersByOwner.computeIfAbsent(folder.getOwnerId(), id -> new ArrayList<>()).add(folder));
        files.forEach(file -> filesByOwner.computeIfAbsent(file.getOwnerId(), id -> new ArrayList<>()).add(file));

        Set<UUID> owners = new HashSet<>(foldersByOwner.keySet());
        owners.addAll(filesByOwner.keySet());
        for (UUID ownerId : owners) {
            purge(ownerId, foldersByOwner.getOrDefault(ownerId, List.of()), filesByOwner.getOrDefault(ownerId, List.of()));
        }
        return folders.size() + files.size();
    }

    /**
     * Removes the folders (with everything inside, at any depth) and the files from the database
     * and from the storage, and gives their space back to the user.
     */
    private void purge(UUID ownerId, List<Folder> folders, List<FileEntity> files) {
        Set<UUID> folderIds = new LinkedHashSet<>();
        for (Folder folder : folders) {
            folderIds.addAll(folderRepository.findSubtreeIds(ownerId, folder.getId()));
        }

        // Every file inside those folders, whether it was trashed on its own or not.
        List<StoredObject> stored = new ArrayList<>();
        if (!folderIds.isEmpty()) {
            stored.addAll(fileRepository.findStoredObjectsInFolders(ownerId, folderIds));
        }

        // Plus the files trashed on their own, unless they were inside those folders (already counted).
        List<UUID> fileIds = new ArrayList<>();
        for (FileEntity file : files) {
            fileIds.add(file.getId());
            boolean alreadyCounted = file.getFolder() != null && folderIds.contains(file.getFolder().getId());
            if (!alreadyCounted) {
                stored.add(new StoredObject(file.getStorageKey(), file.getSizeBytes(), file.getThumbnailKey()));
            }
        }

        // One DELETE for each table. The database's ON DELETE CASCADE removes what is inside the folders.
        if (!fileIds.isEmpty()) {
            fileRepository.deleteAllByIdInBatch(fileIds);
        }
        if (!folderIds.isEmpty()) {
            folderRepository.deleteAllByIdInBatch(folderIds);
        }

        long bytes = stored.stream().mapToLong(StoredObject::sizeBytes).sum();
        if (bytes > 0) {
            userRepository.releaseStorage(ownerId, bytes);
        }

        List<String> keys = new ArrayList<>();
        for (StoredObject object : stored) {
            keys.add(object.storageKey());
            if (object.thumbnailKey() != null) {
                keys.add(object.thumbnailKey());
            }
        }
        if (!keys.isEmpty()) {
            storageService.deleteAll(keys);
        }
    }

    // ---------- helpers ----------

    /** Only things that were moved to the trash themselves; a file inside a trashed folder comes back with it. */
    private FileEntity findTrashedFile(UUID ownerId, UUID fileId) {
        return fileRepository.findByIdAndOwnerId(fileId, ownerId)
                .filter(file -> file.getDeletedAt() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found in the trash"));
    }

    private Folder findTrashedFolder(UUID ownerId, UUID folderId) {
        return folderRepository.findByIdAndOwnerId(folderId, ownerId)
                .filter(folder -> folder.getDeletedAt() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Folder not found in the trash"));
    }
}
