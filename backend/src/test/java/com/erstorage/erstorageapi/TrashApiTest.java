package com.erstorage.erstorageapi;

import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.folder.FolderContentsResponse;
import com.erstorage.erstorageapi.folder.FolderResponse;
import com.erstorage.erstorageapi.trash.TrashResponse;
import com.erstorage.erstorageapi.trash.TrashService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

class TrashApiTest extends IntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TrashService trashService;

    @Test
    void aDeletedFileLeavesItsFolderAndAppearsInTheTrash() {
        String token = registerAndLogin(uniqueEmail());
        FileResponse file = upload(token, "notes.txt", "hello", FileResponse.class).getBody();

        delete(token, "/api/v1/files/{id}", file.id());

        assertThat(root(token).files()).isEmpty();
        TrashResponse trash = trash(token);
        assertThat(trash.files()).singleElement().satisfies(trashed -> {
            assertThat(trashed.name()).isEqualTo("notes.txt");
            assertThat(trashed.deletedAt()).isNotNull();
        });
        assertThat(trash.retentionDays()).isEqualTo(30);
    }

    @Test
    void aRestoredFileGoesBackWhereItWas() {
        String token = registerAndLogin(uniqueEmail());
        FolderResponse work = createFolder(token, "Work", null).getBody();
        FileResponse file = upload(token, "notes.txt", "hello", work.id(), FileResponse.class).getBody();
        delete(token, "/api/v1/files/{id}", file.id());

        ResponseEntity<FileResponse> restored = post(token, "/api/v1/trash/files/{id}/restore", file.id(), FileResponse.class);

        assertThat(restored.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(restored.getBody().folderId()).isEqualTo(work.id());
        assertThat(restored.getBody().deletedAt()).isNull();
        assertThat(trash(token).files()).isEmpty();
    }

    @Test
    void aRestoredFileWhoseNameIsTakenGetsANumber() {
        String token = registerAndLogin(uniqueEmail());
        FileResponse old = upload(token, "notes.txt", "old", FileResponse.class).getBody();
        delete(token, "/api/v1/files/{id}", old.id());
        upload(token, "notes.txt", "new", FileResponse.class);

        FileResponse restored = post(token, "/api/v1/trash/files/{id}/restore", old.id(), FileResponse.class).getBody();

        assertThat(restored.name()).isEqualTo("notes (1).txt");
    }

    @Test
    void aFolderInTheTrashHidesEverythingInside() {
        String token = registerAndLogin(uniqueEmail());
        FolderResponse work = createFolder(token, "Work", null).getBody();
        upload(token, "notes.txt", "hello", work.id(), FileResponse.class);

        delete(token, "/api/v1/folders/{id}", work.id());

        assertThat(root(token).folders()).isEmpty();
        assertThat(get(token, "/api/v1/folders/{id}", work.id()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(upload(token, "more.txt", "x", work.id(), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trash(token).folders()).singleElement()
                .satisfies(folder -> assertThat(folder.name()).isEqualTo("Work"));
        assertThat(trash(token).files()).isEmpty();
    }

    @Test
    void aFileWhoseFolderIsAlsoInTheTrashIsRestoredToMyFiles() {
        String token = registerAndLogin(uniqueEmail());
        FolderResponse work = createFolder(token, "Work", null).getBody();
        FileResponse file = upload(token, "notes.txt", "hello", work.id(), FileResponse.class).getBody();
        delete(token, "/api/v1/files/{id}", file.id());
        delete(token, "/api/v1/folders/{id}", work.id());

        FileResponse restored = post(token, "/api/v1/trash/files/{id}/restore", file.id(), FileResponse.class).getBody();

        assertThat(restored.folderId()).isNull();
        assertThat(root(token).files()).singleElement()
                .satisfies(back -> assertThat(back.name()).isEqualTo("notes.txt"));
    }

    @Test
    void emptyingTheTrashGivesTheSpaceBackAndRemovesTheBytes() {
        String token = registerAndLogin(uniqueEmail());
        FolderResponse work = createFolder(token, "Work", null).getBody();
        upload(token, "inside.txt", "abc", work.id(), FileResponse.class);
        FileResponse loose = upload(token, "loose.txt", "abcde", FileResponse.class).getBody();
        delete(token, "/api/v1/folders/{id}", work.id());
        delete(token, "/api/v1/files/{id}", loose.id());
        assertThat(usedBytes(token)).isEqualTo(8);

        ResponseEntity<Void> response = client.delete()
                .uri("/api/v1/trash")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toBodilessEntity();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(usedBytes(token)).isZero();
        assertThat(trash(token).folders()).isEmpty();
        assertThat(trash(token).files()).isEmpty();
        verify(storageService).deleteAll(argThat(keys -> keys.size() == 2));
    }

    @Test
    void thingsInTheTrashForMoreThan30DaysAreDeletedByThemselves() {
        String email = uniqueEmail();
        String token = registerAndLogin(email);
        FileResponse old = upload(token, "old.txt", "abc", FileResponse.class).getBody();
        FileResponse recent = upload(token, "recent.txt", "abcde", FileResponse.class).getBody();
        delete(token, "/api/v1/files/{id}", old.id());
        delete(token, "/api/v1/files/{id}", recent.id());
        jdbcTemplate.update("UPDATE files SET deleted_at = now() - interval '31 days' WHERE id = ?", old.id());

        trashService.purgeExpired();

        assertThat(trash(token).files()).singleElement()
                .satisfies(file -> assertThat(file.name()).isEqualTo("recent.txt"));
        assertThat(usedBytes(token)).isEqualTo(5);
    }

    @Test
    void otherUsersCannotTouchYourTrash() {
        String owner = registerAndLogin(uniqueEmail());
        String stranger = registerAndLogin(uniqueEmail());
        FileResponse file = upload(owner, "private.txt", "secret", FileResponse.class).getBody();
        delete(owner, "/api/v1/files/{id}", file.id());

        assertThat(post(stranger, "/api/v1/trash/files/{id}/restore", file.id(), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete(stranger, "/api/v1/trash/files/{id}", file.id()).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trash(stranger).files()).isEmpty();
    }

    // ---------- helpers ----------

    private ResponseEntity<Void> delete(String token, String uri, UUID id) {
        return client.delete()
                .uri(uri, id)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toBodilessEntity();
    }

    private <T> ResponseEntity<T> post(String token, String uri, UUID id, Class<T> type) {
        return client.post()
                .uri(uri, id)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toEntity(type);
    }

    private ResponseEntity<String> get(String token, String uri, UUID id) {
        return client.get()
                .uri(uri, id)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toEntity(String.class);
    }

    private FolderContentsResponse root(String token) {
        return client.get()
                .uri("/api/v1/folders/root")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(FolderContentsResponse.class);
    }

    private TrashResponse trash(String token) {
        return client.get()
                .uri("/api/v1/trash")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(TrashResponse.class);
    }
}
