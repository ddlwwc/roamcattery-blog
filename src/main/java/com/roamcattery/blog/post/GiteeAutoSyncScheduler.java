package com.roamcattery.blog.post;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class GiteeAutoSyncScheduler {

    private final GiteeSyncService syncService;
    private final Clock clock;
    private volatile boolean ready;
    private volatile LocalDateTime anchor;

    public GiteeAutoSyncScheduler(GiteeSyncService syncService, Clock clock) {
        this.syncService = syncService;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(1)
    public void onReady() {
        LocalDateTime latestScheduled = syncService.latestScheduledStartedAt();
        anchor = latestScheduled != null ? latestScheduled : LocalDateTime.now(clock);
        ready = true;
    }

    public void resetAnchor() {
        anchor = LocalDateTime.now(clock);
    }

    @Scheduled(fixedDelayString = "${blog.gitee.auto-sync-check-ms:60000}",
            initialDelayString = "${blog.gitee.auto-sync-check-ms:60000}")
    public void check() {
        if (!ready) {
            return;
        }
        AutoSyncInterval interval = syncService.autoSyncInterval();
        if (interval == AutoSyncInterval.OFF) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (anchor == null) {
            anchor = now;
        }
        if (now.isBefore(anchor.plusHours(interval.getHours()))) {
            return;
        }
        if (!syncService.canAutoSync() || syncService.hasRunningTask()) {
            return;
        }
        try {
            SyncTask task = syncService.startSync("SCHEDULED");
            anchor = task.getStartedAt() != null ? task.getStartedAt() : now;
        } catch (RuntimeException ignored) {
            // 配置或令牌暂不可用等错误留待下一次检查；已启动的任务会按历史记录持久化
        }
    }
}
