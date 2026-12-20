package com.toystore.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ImageStorageService {
    private static final Map<String, String> EXTENSIONS = Map.of(
        "image/jpeg", ".jpg",
        "image/png", ".png",
        "image/webp", ".webp"
    );

    @Value("${toystore.images.upload-dir:./uploads/images}")
    private String uploadDirectory;

    public String store(MultipartFile image) throws IOException {
        String extension = EXTENSIONS.get(image.getContentType());
        if (image.isEmpty() || extension == null) {
            throw new IllegalArgumentException("Chỉ nhận ảnh JPEG, PNG hoặc WebP không rỗng.");
        }
        Path root = Path.of(uploadDirectory).toAbsolutePath().normalize();
        Files.createDirectories(root);
        String filename = UUID.randomUUID() + extension;
        Path destination = root.resolve(filename).normalize();
        if (!destination.getParent().equals(root)) {
            throw new IllegalArgumentException("Tên tệp ảnh không hợp lệ.");
        }
        image.transferTo(destination);
        return "/images/toys/" + filename;
    }

    public Path locate(String filename) {
        Path root = Path.of(uploadDirectory).toAbsolutePath().normalize();
        Path candidate = root.resolve(filename).normalize();
        return candidate.getParent() != null && candidate.getParent().equals(root)
            ? candidate : null;
    }
}
