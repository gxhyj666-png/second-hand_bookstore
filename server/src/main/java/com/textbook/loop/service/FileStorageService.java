package com.textbook.loop.service;

import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 文件存储门面：业务代码只依赖它，具体落盘位置由 app.upload-provider 决定。
 *
 * <p>LOCAL：写到 app.upload-dir（开发 ./data/uploads，线上容器 /data/uploads，挂载到 /opt/uploads）。
 * OSS：预留给阿里云对象存储，接 SDK 后只改本类，FileController / 前端 URL 约定都不变。</p>
 */
@Service
public class FileStorageService {

    private final AppProps props;
    private final Path root;

    public FileStorageService(AppProps props) {
        this.props = props;
        this.root = Paths.get(props.getUploadDir()).toAbsolutePath().normalize();
    }

    public Map<String, Object> store(MultipartFile file, String month, String name, String ext, boolean video)
            throws IOException {
        String provider = props.getUploadProvider() == null ? "LOCAL" : props.getUploadProvider().trim().toUpperCase();
        if ("OSS".equals(provider)) {
            // OSS 需要 AccessKey 与 SDK；未配置时给出可读提示，而不是把文件偷偷写本地导致地址对不上
            if (isBlank(props.getOssEndpoint()) || isBlank(props.getOssBucket())
                    || isBlank(props.getOssAccessKeyId()) || isBlank(props.getOssAccessKeySecret())) {
                throw BizException.badRequest("OSS 尚未配置（endpoint / bucket / AccessKey），请先切回 LOCAL 或补齐 app.oss-*");
            }
            // 真实上传待接入阿里云 OSS SDK；接口契约先固定，业务侧无需再改
            throw BizException.badRequest("OSS 通道已预留，但尚未接入上传 SDK；当前请使用 LOCAL");
        }

        Path dir = root.resolve(month);
        Files.createDirectories(dir);
        Path target = dir.resolve(name);
        file.transferTo(target.toFile());

        // 返回站内相对地址：前端 <img>/<video> 直接用它，开发期走 Vite 的 /api 代理，
        // 线上走 Nginx 的 /api 反代。别用绝对地址——容器内的主机名对浏览器没有意义。
        String url = "/api/v1/files/" + month + "/" + name;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", url);
        data.put("path", "/v1/files/" + month + "/" + name);
        data.put("name", name);
        data.put("size", file.getSize());
        data.put("contentType", file.getContentType());
        data.put("kind", video ? "video" : "image");
        data.put("provider", "LOCAL");
        return data;
    }

    public Path localPath(String month, String name) {
        return root.resolve(month).resolve(name).normalize();
    }

    public Path root() {
        return root;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
