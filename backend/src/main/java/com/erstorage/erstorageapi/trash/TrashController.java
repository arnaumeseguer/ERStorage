package com.erstorage.erstorageapi.trash;

import com.erstorage.erstorageapi.auth.CurrentUser;
import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.folder.FolderResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Moving things into the trash is DELETE /files/{id} or /folders/{id}; this is everything after that. */
@RestController
@RequestMapping("/api/v1/trash")
public class TrashController {

    private final TrashService trashService;

    public TrashController(TrashService trashService) {
        this.trashService = trashService;
    }

    @GetMapping
    public TrashResponse list(@AuthenticationPrincipal Jwt jwt) {
        return trashService.list(CurrentUser.id(jwt));
    }

    @PostMapping("/files/{id}/restore")
    public FileResponse restoreFile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return trashService.restoreFile(CurrentUser.id(jwt), id);
    }

    @PostMapping("/folders/{id}/restore")
    public FolderResponse restoreFolder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return trashService.restoreFolder(CurrentUser.id(jwt), id);
    }

    @DeleteMapping("/files/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        trashService.deleteFile(CurrentUser.id(jwt), id);
    }

    @DeleteMapping("/folders/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteFolder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        trashService.deleteFolder(CurrentUser.id(jwt), id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void empty(@AuthenticationPrincipal Jwt jwt) {
        trashService.empty(CurrentUser.id(jwt));
    }
}
