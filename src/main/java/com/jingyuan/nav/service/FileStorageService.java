package com.jingyuan.nav.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * 项目文档存服务器本地目录：{root}/{projectId}/{uuid}{ext}
 * 原始文件名存数据库，磁盘用 UUID，避免中文/特殊字符与路径穿越。
 */
@Service
public class FileStorageService {

    private final Path root;

    public FileStorageService(@Value("${nav.files.dir:./files}") String dir) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建文件存储目录: " + this.root, e);
        }
    }

    public Path getRoot() {
        return root;
    }

    public String store(long projectId, String originalName, MultipartFile file) throws IOException {
        String ext = "";
        int dot = originalName.lastIndexOf('.');
        if (dot > -1 && dot < originalName.length() - 1) {
            ext = originalName.substring(dot).toLowerCase();
            if (ext.length() > 16 || !ext.matches("\\.[a-z0-9]{1,10}")) {
                ext = "";
            }
        }
        String key = UUID.randomUUID().toString().replace("-", "") + ext;
        Path dir = root.resolve(String.valueOf(projectId));
        Files.createDirectories(dir);
        Path target = dir.resolve(key);
        file.transferTo(target.toFile());
        return key;
    }

    public Path resolve(long projectId, String fileKey) {
        Path p = root.resolve(String.valueOf(projectId)).resolve(fileKey).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return p;
    }

    public void delete(long projectId, String fileKey) {
        try {
            Files.deleteIfExists(resolve(projectId, fileKey));
        } catch (Exception ignored) {
        }
    }

    /* ---------- 通用 bucket（知识分享等用）：{root}/{bucket}/{id}/{uuid}{ext} ---------- */

    public String store(String bucket, long id, String originalName, MultipartFile file) throws IOException {
        String ext = "";
        int dot = originalName.lastIndexOf('.');
        if (dot > -1 && dot < originalName.length() - 1) {
            ext = originalName.substring(dot).toLowerCase();
            if (ext.length() > 16 || !ext.matches("\\.[a-z0-9]{1,10}")) {
                ext = "";
            }
        }
        String key = UUID.randomUUID().toString().replace("-", "") + ext;
        Path dir = root.resolve(bucket).resolve(String.valueOf(id));
        Files.createDirectories(dir);
        Path target = dir.resolve(key);
        file.transferTo(target.toFile());
        return key;
    }

    public Path resolve(String bucket, long id, String fileKey) {
        Path p = root.resolve(bucket).resolve(String.valueOf(id)).resolve(fileKey).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("非法文件路径");
        }
        return p;
    }

    public void delete(String bucket, long id, String fileKey) {
        try {
            Files.deleteIfExists(resolve(bucket, id, fileKey));
        } catch (Exception ignored) {
        }
    }
}
