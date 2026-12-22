package com.social.service;

import io.imagekit.client.ImageKitClient;
import io.imagekit.client.okhttp.ImageKitOkHttpClient;
import io.imagekit.models.files.FileDeleteParams;
import io.imagekit.models.files.FileUploadParams;
import io.imagekit.models.files.FileUploadResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Optional;

/** Uploads post images to ImageKit and deletes them again. Only the URL and file id are stored in MongoDB. */
@Service
public class ImageService {
    private static final Logger log = LoggerFactory.getLogger(ImageService.class);
    private static final long MAX_BYTES = 10L * 1024 * 1024;

    public record Uploaded(String url, String fileId) {}

    private final String privateKey;
    private ImageKitClient client;

    public ImageService(@Value("${imagekit.private-key:}") String privateKey) {
        this.privateKey = privateKey;
    }

    private synchronized ImageKitClient client() {
        if (privateKey == null || privateKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Image upload is not configured. Set the IMAGEKIT_PRIVATE_KEY environment variable.");
        }
        if (client == null) {
            client = ImageKitOkHttpClient.builder().privateKey(privateKey).build();
        }
        return client;
    }

    public Uploaded upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No image selected");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image is too large (max 10 MB)");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the image");
        }
        String ext = detectExtension(data);
        if (ext == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only JPG, PNG, GIF or WebP images are allowed");
        }
        ImageKitClient c = client();
        try {
            FileUploadParams params = FileUploadParams.builder()
                    .file(data)
                    .fileName("post." + ext)
                    .build();
            FileUploadResponse res = c.files().upload(params);
            String url = text(res.url());
            String fileId = text(res.fileId());
            if (url == null) throw new IllegalStateException("ImageKit returned no URL");
            return new Uploaded(url, fileId);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("ImageKit upload failed", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not upload the image. Try again.");
        }
    }

    /** Best-effort delete; a failure here must never block deleting the post. */
    public void delete(String fileId) {
        if (fileId == null || fileId.isBlank() || privateKey == null || privateKey.isBlank()) return;
        try {
            client().files().delete(FileDeleteParams.builder().fileId(fileId).build());
        } catch (Exception e) {
            log.warn("Could not delete ImageKit file {}", fileId, e);
        }
    }

    /** Checks the real file signature instead of trusting the file name or Content-Type header. */
    private static String detectExtension(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length > 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    /** SDK getters may return a plain String or an Optional depending on the version; handle both. */
    private static String text(Object value) {
        if (value instanceof Optional<?> o) return o.map(Object::toString).orElse(null);
        return value == null ? null : value.toString();
    }
}
