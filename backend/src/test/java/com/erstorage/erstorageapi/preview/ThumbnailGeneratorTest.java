package com.erstorage.erstorageapi.preview;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ThumbnailGeneratorTest {

    private final ThumbnailGenerator generator = new ThumbnailGenerator();

    @Test
    void bigImagesAreShrunkKeepingTheirShape() throws IOException {
        byte[] png = image(1600, 800);

        byte[] thumbnail = generator.generate(PreviewType.IMAGE, png.length, new ByteArrayResource(png)).orElseThrow();

        BufferedImage result = ImageIO.read(new ByteArrayInputStream(thumbnail));
        assertThat(result.getWidth()).isEqualTo(ThumbnailGenerator.MAX_SIDE);
        assertThat(result.getHeight()).isEqualTo(ThumbnailGenerator.MAX_SIDE / 2);
    }

    @Test
    void theFirstPageOfAPdfBecomesTheThumbnail() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            document.addPage(new PDPage(PDRectangle.A4));
            document.save(bytes);
            pdf = bytes.toByteArray();
        }

        byte[] thumbnail = generator.generate(PreviewType.PDF, pdf.length, new ByteArrayResource(pdf)).orElseThrow();

        BufferedImage result = ImageIO.read(new ByteArrayInputStream(thumbnail));
        assertThat(result.getHeight()).isEqualTo(ThumbnailGenerator.MAX_SIDE);
        assertThat(result.getWidth()).isLessThan(result.getHeight());
    }

    @Test
    void brokenFilesGiveNoThumbnailInsteadOfAnError() {
        byte[] notAnImage = "this is not a picture".getBytes(StandardCharsets.UTF_8);

        assertThat(generator.generate(PreviewType.IMAGE, notAnImage.length, new ByteArrayResource(notAnImage))).isEmpty();
        assertThat(generator.generate(PreviewType.PDF, notAnImage.length, new ByteArrayResource(notAnImage))).isEmpty();
    }

    @Test
    void textFilesGetNoThumbnail() {
        byte[] text = "hello".getBytes(StandardCharsets.UTF_8);

        assertThat(generator.generate(PreviewType.TEXT, text.length, new ByteArrayResource(text))).isEmpty();
    }

    private static byte[] image(int width, int height) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }
}
