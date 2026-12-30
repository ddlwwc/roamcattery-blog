package com.roamcattery.blog.post;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;

@TableName("post")
public class Post {

    public static final DateTimeFormatter INPUT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String summary;
    private String contentMd;
    private String contentText;
    @TableField("word_count")
    private Integer wordCount;
    private String kind;
    private String filePath;
    private String sourcePath;
    private String dirPath;
    private boolean draft;
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime publishedAt;
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime scheduledAt;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime deletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableField(exist = false)
    private String fileSizeText;
    @TableField(exist = false)
    private List<Tag> tags = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getContentMd() {
        return contentMd;
    }

    public void setContentMd(String contentMd) {
        this.contentMd = contentMd;
    }

    public String getContentText() {
        return contentText;
    }

    public void setContentText(String contentText) {
        this.contentText = contentText;
    }

    public int getWordCount() {
        return wordCount == null ? 0 : wordCount;
    }

    public void setWordCount(Integer wordCount) {
        this.wordCount = wordCount;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getSourcePath() {
        return sourcePath;
    }

    public void setSourcePath(String sourcePath) {
        this.sourcePath = sourcePath;
    }

    public String getDirPath() {
        return dirPath;
    }

    public void setDirPath(String dirPath) {
        this.dirPath = dirPath;
    }

    public boolean isPdf() {
        return "PDF".equals(kind);
    }

    public boolean isDraft() {
        return draft;
    }

    public void setDraft(boolean draft) {
        this.draft = draft;
    }

    public LocalDateTime getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(LocalDateTime publishedAt) {
        this.publishedAt = publishedAt;
    }

    public LocalDateTime getScheduledAt() {
        return scheduledAt;
    }

    public void setScheduledAt(LocalDateTime scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<Tag> getTags() {
        return tags;
    }

    public void setTags(List<Tag> tags) {
        this.tags = tags == null ? new ArrayList<>() : tags;
    }

    public String getFileSizeText() {
        return fileSizeText;
    }

    public void setFileSizeText(String fileSizeText) {
        this.fileSizeText = fileSizeText;
    }

    public boolean isScheduled() {
        return draft && scheduledAt != null;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public String getDeletedAtText() {
        return deletedAt == null ? "" : deletedAt.format(DATE_TIME_FORMAT);
    }

    public String getUpdatedAtText() {
        return updatedAt == null ? "" : updatedAt.format(DATE_TIME_FORMAT);
    }

    public String getPublishStatusLabel() {
        if (isScheduled()) {
            return "定时发布";
        }
        return draft ? "草稿" : "已发布";
    }

    public String getPublishMode() {
        if (isScheduled()) {
            return "SCHEDULED";
        }
        return draft ? "DRAFT" : "PUBLISH";
    }

    public String getPublishDateText() {
        if (isScheduled() && scheduledAt != null) {
            return scheduledAt.format(DATE_TIME_FORMAT);
        }
        return getPublishedDate();
    }

    public String getScheduledAtInput() {
        return scheduledAt == null ? "" : scheduledAt.format(INPUT_FORMAT);
    }

    public String getPublishedAtInput() {
        return publishedAt == null ? "" : publishedAt.format(INPUT_FORMAT);
    }

    public String getPublishedDate() {
        return publishedAt == null ? "" : publishedAt.format(DATE_FORMAT);
    }

    public String getPublishedYear() {
        return publishedAt == null ? "" : String.format("%04d", publishedAt.getYear());
    }

    public String getPublishedMonth() {
        return publishedAt == null ? "" : String.format("%02d", publishedAt.getMonthValue());
    }

    public String getPublishedDay() {
        return publishedAt == null ? "" : String.format("%02d", publishedAt.getDayOfMonth());
    }

    public int getReadingMinutes() {
        return Math.max(1, (int) Math.ceil(getWordCount() / 300.0));
    }

    public static int countWords(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) {
                count++;
                inWord = false;
            } else if (Character.isLetterOrDigit(codePoint)) {
                if (!inWord) {
                    count++;
                    inWord = true;
                }
            } else {
                inWord = false;
            }
        }
        return count;
    }

    public String getReadingInfo() {
        if (isPdf()) {
            return fileSizeText == null || fileSizeText.isBlank()
                    ? "PDF 文档"
                    : "PDF 文档 · " + fileSizeText;
        }
        return "约 " + getWordCount() + " 字 · " + getReadingMinutes() + " 分钟";
    }
}
