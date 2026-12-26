package com.erstorage.erstorageapi;

import com.erstorage.erstorageapi.file.FileResponse;
import com.erstorage.erstorageapi.file.PreviewUrlResponse;
import com.erstorage.erstorageapi.folder.FolderContentsResponse;
import com.erstorage.erstorageapi.preview.PreviewType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PreviewApiTest extends IntegrationTestBase {

    private static final String VIEW_URL = "https://storage.example/view";

    @BeforeEach
    void storageGivesViewLinks() {
        when(storageService.createViewUrl(anyString(), any(), anyString(), any(Duration.class))).thenReturn(VIEW_URL);
    }

    @Test
    void uploadingAnImageSavesAThumbnailAndTheListShowsIt() throws IOException {
        String token = registerAndLogin(uniqueEmail());

        ResponseEntity<FileResponse> response = uploadBytes(token, "photo.png", png(800, 400), null, FileResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().previewType()).isEqualTo(PreviewType.IMAGE);
        verify(storageService).store(endsWith("-thumb"), any(), anyLong(), eq("image/jpeg"));

        FolderContentsResponse root = client.get()
                .uri("/api/v1/folders/root")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .body(FolderContentsResponse.class);

        assertThat(root.files()).singleElement()
                .satisfies(file -> assertThat(file.thumbnailUrl()).isEqualTo(VIEW_URL));
    }

    @Test
    void textFilesCanBePreviewedButGetNoThumbnail() {
        String token = registerAndLogin(uniqueEmail());
        FileResponse file = upload(token, "notes.txt", "hello", FileResponse.class).getBody();

        assertThat(file.previewType()).isEqualTo(PreviewType.TEXT);
        assertThat(file.thumbnailUrl()).isNull();
        verify(storageService, never()).store(endsWith("-thumb"), any(), anyLong(), anyString());

        ResponseEntity<PreviewUrlResponse> preview = client.get()
                .uri("/api/v1/files/{id}/preview", file.id())
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toEntity(PreviewUrlResponse.class);

        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preview.getBody().type()).isEqualTo(PreviewType.TEXT);
        assertThat(preview.getBody().url()).isEqualTo(VIEW_URL);
        verify(storageService).createViewUrl(startsWith("users/"), eq("notes.txt"), eq("text/plain; charset=utf-8"),
                any(Duration.class));
    }

    @Test
    void filesThatCannotBeShownAreNotPreviewed() {
        String token = registerAndLogin(uniqueEmail());
        FileResponse file = upload(token, "archive.zip", "PK", FileResponse.class).getBody();

        assertThat(file.previewType()).isNull();

        ResponseEntity<String> preview = client.get()
                .uri("/api/v1/files/{id}/preview", file.id())
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .retrieve()
                .toEntity(String.class);

        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void deletingAFileAlsoDeletesItsThumbnail() throws IOException {
        String token = registerAndLogin(uniqueEmail());
        FileResponse file = uploadBytes(token, "photo.png", png(100, 100), null, FileResponse.class).getBody();

        for (String uri : new String[]{"/api/v1/files/{id}", "/api/v1/trash/files/{id}"}) {
            client.delete()
                    .uri(uri, file.id())
                    .header(HttpHeaders.AUTHORIZATION, bearer(token))
                    .retrieve()
                    .toBodilessEntity();
        }

        verify(storageService).deleteAll(argThat(keys -> keys.stream().anyMatch(key -> key.endsWith("-thumb"))));
    }

    @Test
    void anotherUserCannotPreviewYourFiles() {
        String owner = registerAndLogin(uniqueEmail());
        String stranger = registerAndLogin(uniqueEmail());
        FileResponse file = upload(owner, "private.txt", "secret", FileResponse.class).getBody();

        ResponseEntity<String> preview = client.get()
                .uri("/api/v1/files/{id}/preview", file.id())
                .header(HttpHeaders.AUTHORIZATION, bearer(stranger))
                .retrieve()
                .toEntity(String.class);

        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static byte[] png(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(34, 197, 94));
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }
}
