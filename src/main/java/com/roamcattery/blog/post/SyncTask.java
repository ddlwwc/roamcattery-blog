package com.roamcattery.blog.post;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public class SyncTask {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_ERRORS = 100;

    private final String id;
    private final String repo;
    private final String branch;
    private final String path;
    private final String trigger;
    private final LocalDateTime startedAt;
    private final AtomicInteger processed = new AtomicInteger();
    private final AtomicInteger created = new AtomicInteger();
    private final AtomicInteger updated = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();
    private final List<String> errors = Collections.synchronizedList(new ArrayList<>());
    private volatile LocalDateTime finishedAt;
    private volatile String status = "RUNNING";
    private volatile String message = "";
    private volatile int total;
    private volatile boolean errorsTruncated;

    public SyncTask(String id, String repo, String branch, String path, String trigger, LocalDateTime startedAt) {
        this.id = id;
        this.repo = repo;
        this.branch = branch;
        this.path = path == null ? "" : path;
        this.trigger = normalizeTrigger(trigger);
        this.startedAt = startedAt;
    }

    public SyncTask(String id, String repo, String branch, String path, String trigger, String status,
                    int total, int processed, int created, int updated, int failed, List<String> errors,
                    boolean errorsTruncated, String message, LocalDateTime startedAt, LocalDateTime finishedAt) {
        this.id = id;
        this.repo = repo;
        this.branch = branch;
        this.path = path == null ? "" : path;
        this.trigger = normalizeTrigger(trigger);
        this.status = status == null ? "FAILED" : status;
        this.total = total;
        this.processed.set(processed);
        this.created.set(created);
        this.updated.set(updated);
        this.failed.set(failed);
        if (errors != null) {
            this.errors.addAll(errors);
        }
        this.errorsTruncated = errorsTruncated;
        this.message = message == null ? "" : message;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
    }

    private static String normalizeTrigger(String trigger) {
        return "SCHEDULED".equals(trigger) ? "SCHEDULED" : "MANUAL";
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public void incrementProcessed() {
        processed.incrementAndGet();
    }

    public void incrementCreated() {
        created.incrementAndGet();
    }

    public void incrementUpdated() {
        updated.incrementAndGet();
    }

    public void addError(String error) {
        failed.incrementAndGet();
        String clean = error == null ? "" : error.replace('\r', ' ').replace('\n', ' ');
        synchronized (errors) {
            if (errors.size() < MAX_ERRORS) {
                errors.add(clean);
            } else {
                errorsTruncated = true;
            }
        }
    }

    public void finish(String status, String message, LocalDateTime finishedAt) {
        this.status = status;
        this.message = message == null ? "" : message;
        this.finishedAt = finishedAt;
    }

    public String getId() {
        return id;
    }

    public String getRepo() {
        return repo;
    }

    public String getBranch() {
        return branch;
    }

    public String getPath() {
        return path;
    }

    public String getTrigger() {
        return trigger;
    }

    public String getTriggerLabel() {
        return "SCHEDULED".equals(trigger) ? "定时" : "手动";
    }

    public String getStatus() {
        return status;
    }

    public boolean isRunning() {
        return "RUNNING".equals(status);
    }

    public String getMessage() {
        return message;
    }

    public int getTotal() {
        return total;
    }

    public int getProcessed() {
        return processed.get();
    }

    public int getCreated() {
        return created.get();
    }

    public int getUpdated() {
        return updated.get();
    }

    public int getFailed() {
        return failed.get();
    }

    public List<String> getErrors() {
        synchronized (errors) {
            return new ArrayList<>(errors);
        }
    }

    public boolean isErrorsTruncated() {
        return errorsTruncated;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public String getStartedAtText() {
        return startedAt == null ? "" : startedAt.format(TIME_FORMAT);
    }

    public String getFinishedAtText() {
        return finishedAt == null ? "" : finishedAt.format(TIME_FORMAT);
    }

    public String getStatusLabel() {
        return switch (status) {
            case "RUNNING" -> "同步中";
            case "SUCCESS" -> "已完成";
            case "PARTIAL_FAILED" -> "部分失败";
            default -> "失败";
        };
    }

    public String getStatusCss() {
        return switch (status) {
            case "RUNNING" -> "running";
            case "SUCCESS" -> "success";
            default -> "failed";
        };
    }

    public int getProgressPercent() {
        if (total <= 0) {
            return isRunning() ? 0 : 100;
        }
        return Math.min(100, processed.get() * 100 / total);
    }
}
