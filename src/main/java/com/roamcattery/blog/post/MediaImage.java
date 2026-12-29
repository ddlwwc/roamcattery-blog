package com.roamcattery.blog.post;

import java.time.LocalDateTime;

public class MediaImage {

    private final String relativePath;
    private final String url;
    private final String fileName;
    private final LocalDateTime uploadedAt;
    private final String uploadedAtText;
    private final long sizeBytes;
    private final String sizeText;
    private int referenceCount;

    public MediaImage(String relativePath, String url, String fileName, LocalDateTime uploadedAt,
                      String uploadedAtText, long sizeBytes, String sizeText) {
        this.relativePath = relativePath;
        this.url = url;
        this.fileName = fileName;
        this.uploadedAt = uploadedAt;
        this.uploadedAtText = uploadedAtText;
        this.sizeBytes = sizeBytes;
        this.sizeText = sizeText;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getUrl() {
        return url;
    }

    public String getFileName() {
        return fileName;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public String getUploadedAtText() {
        return uploadedAtText;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getSizeText() {
        return sizeText;
    }

    public int getReferenceCount() {
        return referenceCount;
    }

    public void setReferenceCount(int referenceCount) {
        this.referenceCount = referenceCount;
    }
}
