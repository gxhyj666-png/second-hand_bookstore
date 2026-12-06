package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.BizException;
import com.textbook.loop.service.FileStorageService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 存储接口：图片与视频统一上传，落盘位置由 {@link FileStorageService} 的 provider 决定（LOCAL / OSS）。
 * 返回可直接用于商品封面、七张实拍图、视频与认证材料的 URL。
 */
@RestController
@RequestMapping("/v1/files")
public class FileController {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final List<String> ALLOWED_EXT = List.of(
            "jpg", "jpeg", "png", "webp", "gif", "bmp",
            "mp4", "mov", "m4v", "webm");

    private final FileStorageService storage;

    public FileController(FileStorageService storage) {
        this.storage = storage;
    }

    @PostMapping("/upload")
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                  @RequestParam(defaultValue = "image") String kind) throws IOException {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的文件");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = original.contains(".")
                ? original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED_EXT.contains(ext)) {
            throw BizException.badRequest("不支持的文件类型：" + (ext.isEmpty() ? "未知" : ext));
        }
        boolean video = List.of("mp4", "mov", "m4v", "webm").contains(ext);
        if (video != "video".equalsIgnoreCase(kind)) {
            throw BizException.badRequest(video ? "视频请以 kind=video 上传" : "图片请以 kind=image 上传");
        }
        // 限制写在这里而不是只靠 nginx/Spring：手机随手拍的视频常见几十 MB，
        // 超过 nginx 的 body 上限会在网关层直接 413（前端只能显示「网络异常」），
        // 所以网关放宽到 120MB，真正的业务上限由这里给出可读的中文提示。
        long limit = video ? 100L * 1024 * 1024 : 10L * 1024 * 1024;
        if (file.getSize() > limit) {
            throw BizException.badRequest(video
                    ? "视频不能超过 100MB，请压缩或截短后再上传"
                    : "图片不能超过 10MB，请压缩后再上传");
        }

        String month = LocalDate.now().format(MONTH_FMT);
        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        return ApiResponse.ok(storage.store(file, month, name, ext, video));
    }

    @GetMapping("/{month}/{name}")
    public ResponseEntity<Resource> get(@PathVariable String month, @PathVariable String name) {
        if (!month.matches("\\d{6}") || !name.matches("[A-Za-z0-9]+\\.(jpg|jpeg|png|webp|gif|bmp|mp4|mov|m4v|webm)")) {
            throw BizException.badRequest("文件名不合法");
        }
        Path root = storage.root();
        Path file = storage.localPath(month, name);
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            throw BizException.notFound("文件不存在");
        }
        MediaType type;
        try {
            type = MediaType.parseMediaType(Files.probeContentType(file));
        } catch (IOException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(new FileSystemResource(file));
    }
}
