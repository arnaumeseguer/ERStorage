package com.erstorage.erstorageapi.preview;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Optional;

/**
 * Makes the small JPEG pictures shown in the file list, from images and from the first page of PDFs.
 */
@Component
public class ThumbnailGenerator {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailGenerator.class);

    /** Longest side of a thumbnail, in pixels. Twice what the grid shows, so it stays sharp on HiDPI screens. */
    static final int MAX_SIDE = 320;

    /** Bigger files are not read: decoding them could use too much of the server's memory. */
    private static final long MAX_INPUT_BYTES = 20L * 1024 * 1024;

    private static final float JPEG_QUALITY = 0.8f;

    /**
     * Returns the thumbnail as JPEG bytes, or nothing if this file doesn't get one or it couldn't be made.
     * It never throws: a file without a thumbnail is still a valid upload.
     */
    public Optional<byte[]> generate(PreviewType type, long sizeBytes, InputStreamSource source) {
        if (type == null || !type.hasThumbnail() || sizeBytes > MAX_INPUT_BYTES) {
            return Optional.empty();
        }

        try {
            BufferedImage picture = type == PreviewType.PDF ? renderFirstPage(source) : readImage(source);
            if (picture == null) {
                return Optional.empty();
            }
            return Optional.of(toJpeg(fitInBox(picture)));
        } catch (Exception | LinkageError exception) {
            // LinkageError: missing native graphics libraries on the server, never a reason to fail an upload.
            log.warn("Could not create a {} thumbnail", type, exception);
            return Optional.empty();
        }
    }

    // ---------- images ----------

    private BufferedImage readImage(InputStreamSource source) throws IOException {
        BufferedImage image;
        try (InputStream content = source.getInputStream();
             ImageInputStream stream = ImageIO.createImageInputStream(content)) {
            if (stream == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return null;
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int longest = Math.max(reader.getWidth(0), reader.getHeight(0));

                // Reads only every n-th pixel, so a 6000 px photo never has to fit in memory at full size.
                int step = Math.max(1, longest / (MAX_SIDE * 2));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                image = reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
        return applyOrientation(image, readOrientation(source));
    }

    /** Phones save photos sideways and write the real orientation in the EXIF data (1 = already upright). */
    private int readOrientation(InputStreamSource source) {
        try (InputStream content = source.getInputStream()) {
            Metadata metadata = ImageMetadataReader.readMetadata(content);
            ExifIFD0Directory exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (exif != null && exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                return exif.getInt(ExifIFD0Directory.TAG_ORIENTATION);
            }
        } catch (Exception exception) {
            // No EXIF data, or data it can't read: the picture is used as it is.
        }
        return 1;
    }

    private BufferedImage applyOrientation(BufferedImage image, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return image;
        }

        int width = image.getWidth();
        int height = image.getHeight();
        boolean turnsSideways = orientation >= 5;

        // Where each pixel (x, y) ends up. AffineTransform takes (m00, m10, m01, m11, m02, m12):
        // new x = m00·x + m01·y + m02, new y = m10·x + m11·y + m12.
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);       // mirrored
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height); // upside down
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);      // mirrored, upside down
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);            // mirrored, sideways
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);      // needs turning right
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width); // mirrored, sideways the other way
            default -> new AffineTransform(0, -1, 1, 0, 0, width);      // 8: needs turning left
        };

        BufferedImage upright = new BufferedImage(
                turnsSideways ? height : width,
                turnsSideways ? width : height,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = upright.createGraphics();
        graphics.drawImage(image, transform, null);
        graphics.dispose();
        return upright;
    }

    // ---------- PDFs ----------

    private BufferedImage renderFirstPage(InputStreamSource source) throws IOException {
        try (InputStream content = source.getInputStream();
             PDDocument document = Loader.loadPDF(new RandomAccessReadBuffer(content))) {
            if (document.getNumberOfPages() == 0) {
                return null;
            }

            // A scale of 1 draws the page at 72 dpi. This one makes its longest side exactly MAX_SIDE.
            PDRectangle page = document.getPage(0).getCropBox();
            float longest = Math.max(page.getWidth(), page.getHeight());
            float scale = longest > 0 ? MAX_SIDE / longest : 1f;
            return new PDFRenderer(document).renderImage(0, scale, ImageType.RGB);
        }
    }

    // ---------- output ----------

    /** Shrinks the picture so its longest side is MAX_SIDE, on a white background (JPEG has no transparency). */
    private BufferedImage fitInBox(BufferedImage picture) {
        double ratio = Math.min(1.0, (double) MAX_SIDE / Math.max(picture.getWidth(), picture.getHeight()));
        int width = Math.max(1, (int) Math.round(picture.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(picture.getHeight() * ratio));

        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.drawImage(picture, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    private byte[] toJpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
