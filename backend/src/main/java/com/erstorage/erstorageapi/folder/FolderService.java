package com.erstorage.erstorageapi.folder;

import com.erstorage.erstorageapi.file.FileRepository;
import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.file.FileResponseMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class FolderService {

    private final FolderRepository folderRepository;
    private final FileRepository fileRepository;
    private final FileResponseMapper fileResponses;

    public FolderService(FolderRepository folderRepository, FileRepository fileRepository,
                         FileResponseMapper fileResponses) {
        this.folderRepository = folderRepository;
        this.fileRepository = fileRepository;
        this.fileResponses = fileResponses;
    }

    // --------------> Reading <--------------

    @Transactional(readOnly = true)
    public FolderContentsResponse getFolderContents(UUID ownerId) {
        List<FolderResponse> folders = folderRepository
                .findByOwnerIdAndParentIsNullAndDeletedAtIsNullOrderByNameAsc(ownerId)
                .stream()
                .map(FolderResponse::from)
                .toList();

        List<FileResponse> files = fileRepository
                .findByOwnerIdAndFolderIsNullAndDeletedAtIsNullOrderByNameAsc(ownerId)
                .stream()
                .map(fileResponses::toResponse)
                .toList();

        return new FolderContentsResponse(null, List.of(), folders, files);
    }

    @Transactional(readOnly = true)
    public FolderContentsResponse getContents(UUID ownerId, UUID folderId) {
        Folder folder = findOwned(ownerId, folderId);

        List<FolderResponse> subfolders = folderRepository
                .findByOwnerIdAndParentIdAndDeletedAtIsNullOrderByNameAsc(ownerId, folder.getId())
                .stream()
                .map(FolderResponse::from)
                .toList();

        List<FileResponse> files = fileRepository
                .findByOwnerIdAndFolderIdAndDeletedAtIsNullOrderByNameAsc(ownerId, folder.getId())
                .stream()
                .map(fileResponses::toResponse)
                .toList();

        return new FolderContentsResponse(FolderResponse.from(folder), buildBreadcrumbs(folder), subfolders, files);
    }

    // --------------> changing <--------------

    @Transactional
    public FolderResponse create(UUID ownerId, CreateFolderRequest request) {
        String name = request.name().trim();
        Folder parent = request.parentId() == null ? null : findOwned(ownerId, request.parentId());

        ensureNameAvailable(ownerId, parent, name);

        Folder saved = folderRepository.save(new Folder(ownerId, parent, name));
        return FolderResponse.from(saved);
    }

    @Transactional
    public FolderResponse rename(UUID ownerId, UUID folderId, RenameFolderRequest request) {
        Folder folder = findOwned(ownerId, folderId);
        String newName = request.name().trim();

        if (newName.equals(folder.getName())) {
            return FolderResponse.from(folder);
        }

        ensureNameAvailable(ownerId, folder.getParent(), newName);
        folder.rename(newName);
        return FolderResponse.from(folder);
    }

    @Transactional
    public FolderResponse move(UUID ownerId, UUID folderId, MoveFolderRequest request) {
        Folder folder = findOwned(ownerId, folderId);
        Folder newParent = request.parentId() == null ? null : findOwned(ownerId, request.parentId());

        if (isSelfOrDescendant(folder, newParent)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A folder cannot be moved into itself or none of its subfolders");
        }

        ensureNameAvailable(ownerId, newParent, folder.getName());
        folder.moveTo(newParent);
        return FolderResponse.from(folder);
    }

    /** Moves the folder, with everything inside, to the trash. TrashService restores it or deletes it for good. */
    @Transactional
    public void delete(UUID ownerId, UUID folderId) {
        Folder folder = findOwned(ownerId, folderId);
        folder.moveToTrash(Instant.now());
    }

    // --------------> helpers <--------------

    /** A folder of this user that is in use: one in the trash, or inside one that is, counts as not found. */
    private Folder findOwned(UUID ownerId, UUID folderId) {
        return folderRepository.findByIdAndOwnerId(folderId, ownerId)
                .filter(folder -> !folder.isInTrash())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Folder not found"));
    }

    private void ensureNameAvailable(UUID ownerId, Folder parent, String name) {
        boolean taken = parent == null
                ? folderRepository.existsByOwnerIdAndParentIsNullAndNameAndDeletedAtIsNull(ownerId, name)
                : folderRepository.existsByOwnerIdAndParentIdAndNameAndDeletedAtIsNull(ownerId, parent.getId(), name);

        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A folder named '" + name + "' already exists");
        }
    }

    private List<BreadcrumbItem> buildBreadcrumbs(Folder folder) {
        List<BreadcrumbItem> breadcrumbs = new ArrayList<>();
        Folder current = folder;
        while (current != null) {
            breadcrumbs.addFirst(new BreadcrumbItem(current.getId(), current.getName()));
            current = current.getParent();
        }
        return breadcrumbs;
    }

    private boolean isSelfOrDescendant(Folder folder, Folder target) {
        Folder current = target;
        while (current != null) {
            if (current.getId().equals(folder.getId())) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }
}
