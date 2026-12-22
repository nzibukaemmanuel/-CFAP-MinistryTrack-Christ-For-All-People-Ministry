package com.cfap.ministrytrack.documents;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Local-disk storage behind an interface-sized seam (swap for object storage later). Files are stored under a random
 * key, never under the client's file name, so a name can neither collide nor traverse directories. The content type is
 * derived from the extension of an allow-list and the first bytes must match, so a renamed executable is refused.
 */
@Component
public class FileStorage {
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf", "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "txt", "text/plain");

    private final Path root;
    private final VirusScanner scanner;

    public FileStorage(@Value("${cfap.storage.dir:./data/uploads}") String dir, VirusScanner scanner) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.scanner = scanner;
    }

    public record Stored(String key, String fileName, String contentType, long size) { }

    public static String contentTypeFor(String fileName) {
        int i = fileName.lastIndexOf('.');
        return i < 0 ? "application/octet-stream" : TYPES.getOrDefault(fileName.substring(i + 1).toLowerCase(Locale.ROOT), "application/octet-stream");
    }

    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_REQUIRED", "Choose a file to upload");
        if (file.getSize() > MAX_BYTES) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Files can be at most 10 MB");
        String name = cleanName(file.getOriginalFilename());
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String type = TYPES.get(ext);
        if (type == null) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_TYPE_NOT_ALLOWED", "Allowed types: PDF, PNG, JPG, DOCX, XLSX, PPTX, TXT");
        try (InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(8);
            if (!matches(ext, head)) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_CONTENT_MISMATCH", "The file content does not match its extension");
            try (InputStream scan = file.getInputStream()) { scanner.check(scan, name); }
            String key = UUID.randomUUID().toString();
            Path target = resolve(key);
            Files.createDirectories(target.getParent());
            try (InputStream all = file.getInputStream()) { Files.copy(all, target, StandardCopyOption.REPLACE_EXISTING); }
            return new Stored(key, name, type, file.getSize());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED", "The file could not be saved");
        }
    }

    public InputStream open(String key) throws IOException { return Files.newInputStream(resolve(key)); }

    private Path resolve(String key) {
        Path p = root.resolve(key.substring(0, 2)).resolve(key).normalize();
        if (!p.startsWith(root)) throw new IllegalArgumentException("bad key");
        return p;
    }

    private static boolean matches(String ext, byte[] h) {
        return switch (ext) {
            case "pdf" -> starts(h, '%', 'P', 'D', 'F');
            case "png" -> starts(h, 0x89, 'P', 'N', 'G');
            case "jpg", "jpeg" -> starts(h, 0xFF, 0xD8, 0xFF);
            case "docx", "xlsx", "pptx" -> starts(h, 'P', 'K');
            default -> { for (byte b : h) if (b == 0) yield false; yield true; }
        };
    }

    private static boolean starts(byte[] h, int... sig) {
        if (h.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((h[i] & 0xFF) != sig[i]) return false;
        return true;
    }

    static String cleanName(String original) {
        String n = original == null ? "file" : original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"<>|:*?]", "_").trim();
        if (n.length() > 200) n = n.substring(n.length() - 200);
        return n.isEmpty() ? "file" : n;
    }
}
