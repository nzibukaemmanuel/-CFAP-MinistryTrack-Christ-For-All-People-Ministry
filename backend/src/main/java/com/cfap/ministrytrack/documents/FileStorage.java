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


    // ---- photos, videos and audio for the members portal (larger limits, media types only)
    public record StoredMedia(String key, String fileName, String contentType, long size, String mediaType) { }

    private static final Map<String, String> MEDIA_TYPES = Map.ofEntries(
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"), Map.entry("webp", "image/webp"), Map.entry("gif", "image/gif"),
            Map.entry("mp4", "video/mp4"), Map.entry("mov", "video/quicktime"), Map.entry("webm", "video/webm"),
            Map.entry("mp3", "audio/mpeg"), Map.entry("m4a", "audio/mp4"), Map.entry("ogg", "audio/ogg"), Map.entry("wav", "audio/wav"), Map.entry("weba", "audio/webm"));
    private static final long IMAGE_MAX = 10L * 1024 * 1024, AUDIO_MAX = 50L * 1024 * 1024, VIDEO_MAX = 150L * 1024 * 1024;

    private static final java.util.Set<String> DOCUMENT_EXTENSIONS = java.util.Set.of("pdf", "docx", "xlsx", "pptx", "txt");

    public StoredMedia storeMedia(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "FILE_REQUIRED", "Choose a file to upload");
        String name = cleanName(file.getOriginalFilename());
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String type = MEDIA_TYPES.get(ext);
        boolean document = type == null && DOCUMENT_EXTENSIONS.contains(ext);
        if (document) type = TYPES.get(ext);
        if (type == null) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_TYPE_NOT_ALLOWED", "Allowed: photos (PNG, JPG, WEBP, GIF), video (MP4, MOV, WEBM), audio (MP3, M4A, OGG, WAV) and files (PDF, DOCX, XLSX, PPTX, TXT)");
        String media = document ? "FILE" : type.startsWith("image/") ? "IMAGE" : type.startsWith("video/") ? "VIDEO" : "AUDIO";
        long max = switch (media) { case "IMAGE" -> IMAGE_MAX; case "VIDEO" -> VIDEO_MAX; case "FILE" -> MAX_BYTES; default -> AUDIO_MAX; };
        if (file.getSize() > max) throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "This " + media.toLowerCase(Locale.ROOT) + " can be at most " + (max / 1024 / 1024) + " MB");
        try (InputStream in = file.getInputStream()) {
            if (!(document ? matches(ext, in.readNBytes(8)) : matchesMedia(ext, in.readNBytes(12)))) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_CONTENT_MISMATCH", "The file content does not match its extension");
            try (InputStream scan = file.getInputStream()) { scanner.check(scan, name); }
            String key = UUID.randomUUID().toString();
            Path target = resolve(key);
            Files.createDirectories(target.getParent());
            long size = file.getSize();
            if ("IMAGE".equals(media) && ("png".equals(ext) || "jpg".equals(ext) || "jpeg".equals(ext))) {
                // resize, turn upright and drop metadata (GPS position, camera details) before the photo can be published
                byte[] optimized = ImageOptimizer.optimize(file.getBytes(), ext);
                Files.write(target, optimized);
                size = optimized.length;
            } else {
                try (InputStream all = file.getInputStream()) { Files.copy(all, target, StandardCopyOption.REPLACE_EXISTING); }
            }
            return new StoredMedia(key, name, type, size, media);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED", "The file could not be saved");
        }
    }

    /** The stored file on disk, so it can be served with range requests (video seeking). */
    public Path path(String key) { return resolve(key); }

    private static boolean matchesMedia(String ext, byte[] h) {
        return switch (ext) {
            case "png" -> starts(h, 0x89, 'P', 'N', 'G');
            case "jpg", "jpeg" -> starts(h, 0xFF, 0xD8, 0xFF);
            case "gif" -> starts(h, 'G', 'I', 'F', '8');
            case "webp" -> starts(h, 'R', 'I', 'F', 'F') && h.length >= 12 && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
            case "wav" -> starts(h, 'R', 'I', 'F', 'F');
            case "mp4", "mov", "m4a" -> h.length >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p';
            case "webm", "weba" -> starts(h, 0x1A, 0x45, 0xDF, 0xA3);
            case "ogg" -> starts(h, 'O', 'g', 'g', 'S');
            case "mp3" -> starts(h, 'I', 'D', '3') || (h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0);
            default -> false;
        };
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
