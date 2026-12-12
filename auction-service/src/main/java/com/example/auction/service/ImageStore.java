package com.example.auction.service;

import com.example.auction.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Stores item pictures on disk under random names. The file TYPE is decided by looking at the first bytes of the
 * file (not the name or Content-Type the browser claims), and names are validated on the way out, so nobody can
 * upload a script or read a file outside the upload folder.
 */
@Component
@RequiredArgsConstructor
public class ImageStore {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Pattern NAME = Pattern.compile("^[0-9a-f\\-]{36}\\.(jpg|png|webp|gif)$");

    private final AppProperties props;

    public List<String> saveAll(List<MultipartFile> files) {
        List<MultipartFile> real = files == null ? List.of()
                : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (real.isEmpty()) throw new IllegalArgumentException("Add at least one picture");
        if (real.size() > props.getMaxImages())
            throw new IllegalArgumentException("You can add at most " + props.getMaxImages() + " pictures");

        List<String> saved = new ArrayList<>();
        try {
            for (MultipartFile f : real) saved.add(save(f));
            return saved;
        } catch (RuntimeException e) {
            deleteAll(saved);
            throw e;
        }
    }

    private String save(MultipartFile f) {
        if (f.getSize() > MAX_BYTES) throw new IllegalArgumentException("Each picture must be smaller than 5 MB");
        try {
            byte[] bytes = f.getBytes();
            String ext = sniffExtension(bytes);
            if (ext == null) throw new IllegalArgumentException("Only JPG, PNG, WEBP or GIF pictures are allowed");
            String name = UUID.randomUUID() + "." + ext;
            Files.createDirectories(dir());
            Files.write(dir().resolve(name), bytes);
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Resource load(String name) {
        if (name == null || !NAME.matcher(name).matches()) throw new NoSuchElementException("Picture not found");
        Path p = dir().resolve(name).normalize();
        if (!p.startsWith(dir()) || !Files.isReadable(p)) throw new NoSuchElementException("Picture not found");
        return new FileSystemResource(p);
    }

    public void deleteAll(List<String> names) {
        for (String n : names) {
            try {
                if (NAME.matcher(n).matches()) Files.deleteIfExists(dir().resolve(n));
            } catch (IOException ignored) { /* best effort clean-up */ }
        }
    }

    public static MediaType mediaType(String name) {
        if (name.endsWith(".png")) return MediaType.IMAGE_PNG;
        if (name.endsWith(".gif")) return MediaType.IMAGE_GIF;
        if (name.endsWith(".webp")) return MediaType.parseMediaType("image/webp");
        return MediaType.IMAGE_JPEG;
    }

    private Path dir() {
        return Paths.get(props.getUploadDir()).toAbsolutePath().normalize();
    }

    static String sniffExtension(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }
}
