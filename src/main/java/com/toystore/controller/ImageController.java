package com.toystore.controller;

import org.springframework.core.io.ClassPathResource;
import com.toystore.service.ImageStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.CacheControl;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Trả về ảnh tĩnh nếu có, ngược lại trả về placeholder SVG.
 * Cho phép admin tải ảnh thật lên sau (Phase 5).
 */
@Controller
@RequiredArgsConstructor
public class ImageController {

    private final ImageStorageService imageStorageService;

    @GetMapping("/images/toys/{filename:.+}")
    public ResponseEntity<byte[]> serveToyImage(@PathVariable String filename) {
        if (!filename.matches("[A-Za-z0-9._-]{1,160}")) {
            return placeholder("Đồ chơi");
        }
        Path uploaded = imageStorageService.locate(filename);
        if (uploaded != null && Files.isRegularFile(uploaded)) {
            try {
                MediaType mediaType = MediaType.parseMediaType(
                    Files.probeContentType(uploaded) == null ? "application/octet-stream" : Files.probeContentType(uploaded));
                return ResponseEntity.ok().contentType(mediaType)
                    .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
                    .body(Files.readAllBytes(uploaded));
            } catch (IOException exception) {
                throw new IllegalStateException("Không thể đọc ảnh sản phẩm: " + filename, exception);
            }
        }
        // Thử load ảnh thật
        ClassPathResource resource = new ClassPathResource("static/images/toys/" + filename);
        if (resource.exists()) {
            try {
                return ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(
                            java.net.URLConnection.guessContentTypeFromName(filename) == null
                                ? "application/octet-stream"
                                : java.net.URLConnection.guessContentTypeFromName(filename)))
                        .body(resource.getInputStream().readAllBytes());
            } catch (IOException exception) {
                throw new IllegalStateException("Không thể đọc ảnh sản phẩm: " + filename, exception);
            }
        }
        // Trả về placeholder SVG
        String toyName = filename.replaceAll("-\\d+\\.jpg$", "").replace("-", " ");
        String svg = buildPlaceholderSvg(toyName);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
            .header("X-Content-Type-Options", "nosniff")
            .body(svg.getBytes(StandardCharsets.UTF_8));
    }

    private ResponseEntity<byte[]> placeholder(String label) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
            .body(buildPlaceholderSvg(label).getBytes(StandardCharsets.UTF_8));
    }

    private String buildPlaceholderSvg(String label) {
        return """
            <svg xmlns='http://www.w3.org/2000/svg' width='400' height='400' viewBox='0 0 400 400'>
              <defs>
                <linearGradient id='g' x1='0' y1='0' x2='1' y2='1'>
                  <stop offset='0' stop-color='#FF7043'/>
                  <stop offset='1' stop-color='#FF8A65'/>
                </linearGradient>
              </defs>
              <rect width='400' height='400' fill='#FFF3E0' rx='16'/>
              <rect x='20' y='20' width='360' height='360' fill='url(#g)' rx='12' opacity='0.15'/>
              <text x='200' y='180' text-anchor='middle' font-size='90' font-family='Segoe UI Emoji,Apple Color Emoji,sans-serif'>🧸</text>
              <text x='200' y='240' text-anchor='middle' font-family='Arial,sans-serif' font-size='16'
                    fill='#BF360C' font-weight='bold'>%s</text>
              <text x='200' y='265' text-anchor='middle' font-family='Arial,sans-serif' font-size='12'
                    fill='#E64A19'>ToyStore</text>
            </svg>
            """.formatted(label);
    }
}
