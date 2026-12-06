package com.uie.manager.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 图片等静态资源的读写：上传、按路径取回。 */
@RestController
@RequestMapping("/api")
public class AssetController {

    private static final Set<String> ALLOWED_EXT = Set.of(".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg");
    private static final Map<String, String> MIME = Map.of(
            "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg",
            "gif", "image/gif", "webp", "image/webp", "svg", "image/svg+xml");

    private final Path dataRoot;

    public AssetController(@Value("${uie.data-dir:./data}") String dataDir) {
        this.dataRoot = Paths.get(dataDir).toAbsolutePath().normalize();
    }

    /** 前端上传：{ dir, name, data(base64 dataURL) } */
    @PostMapping("/asset")
    public Map<String, Object> upload(@RequestBody Map<String, Object> body) {
        Path dir = safeDir(String.valueOf(body.getOrDefault("dir", "")));
        String data = String.valueOf(body.getOrDefault("data", ""));

        int comma = data.indexOf(',');
        if (comma < 0 || !data.startsWith("data:image/")) {
            throw ApiException.badRequest("只接受图片");
        }
        String mime = data.substring(5, data.indexOf(';'));
        String ext = switch (mime) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/svg+xml" -> ".svg";
            default -> ".png";
        };

        String base = String.valueOf(body.getOrDefault("name", ""))
                .replaceAll("\\.[^.]+$", "")
                .replaceAll("[^\\w\\u4e00-\\u9fa5\\-]", "_");
        if (base.isEmpty()) base = "img";

        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(base + ext);
            int n = 1;
            while (Files.exists(file)) file = dir.resolve(base + "-" + (n++) + ext);
            Files.write(file, Base64.getDecoder().decode(data.substring(comma + 1)));
            String rel = dataRoot.relativize(file).toString().replace('\\', '/');
            return Map.of("ok", true, "path", rel, "name", file.getFileName().toString());
        } catch (IOException e) {
            throw new IllegalStateException("保存图片失败: " + e.getMessage(), e);
        }
    }

    /** 兼容 multipart 上传 */
    @PostMapping("/asset/upload")
    public Map<String, Object> uploadMultipart(@RequestParam("file") MultipartFile file,
                                               @RequestParam(name = "dir", defaultValue = "") String dir) {
        Path target = safeDir(dir);
        String name = file.getOriginalFilename() == null ? "img" : file.getOriginalFilename();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')).toLowerCase() : ".png";
        if (!ALLOWED_EXT.contains(ext)) throw ApiException.badRequest("只接受图片文件");
        try {
            Files.createDirectories(target);
            Path out = target.resolve(name);
            int n = 1;
            while (Files.exists(out)) {
                String b = name.substring(0, name.length() - ext.length());
                out = target.resolve(b + "-" + (n++) + ext);
            }
            file.transferTo(out);
            return Map.of("ok", true,
                    "path", dataRoot.relativize(out).toString().replace('\\', '/'),
                    "name", out.getFileName().toString());
        } catch (IOException e) {
            throw new IllegalStateException("保存图片失败: " + e.getMessage(), e);
        }
    }

    /** 按相对路径取文件（前端 /files/... 走这里） */
    @GetMapping("/files/{*path}")
    public ResponseEntity<Resource> get(@PathVariable("path") String path) {
        String rel = path.startsWith("/") ? path.substring(1) : path;
        Path file = dataRoot.resolve(rel).normalize();
        if (!file.startsWith(dataRoot) || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }
        String lower = file.getFileName().toString().toLowerCase();
        String ext = lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "";
        MediaType type = MediaType.parseMediaType(MIME.getOrDefault(ext, "application/octet-stream"));
        return ResponseEntity.ok()
                .contentType(type)
                .header("Cache-Control", "no-store")
                .body(new FileSystemResource(file));
    }

    private Path safeDir(String rel) {
        Path p = dataRoot.resolve(rel == null ? "" : rel).normalize();
        if (!p.startsWith(dataRoot)) throw ApiException.badRequest("非法路径");
        return p;
    }
}
