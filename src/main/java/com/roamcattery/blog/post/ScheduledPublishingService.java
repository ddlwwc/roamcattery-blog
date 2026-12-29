package com.roamcattery.blog.post;

import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class ScheduledPublishingService {

    private final PostMapper postMapper;
    private final Clock clock;
    private volatile boolean ready;

    public ScheduledPublishingService(PostMapper postMapper, Clock clock) {
        this.postMapper = postMapper;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        publishDue();
        ready = true;
    }

    @Scheduled(fixedDelayString = "${blog.publish.poll-interval-ms:30000}",
            initialDelayString = "${blog.publish.initial-delay-ms:1000}")
    public void poll() {
        if (!ready) {
            return;
        }
        try {
            publishDue();
        } catch (TransientDataAccessException ignored) {
            // 锁冲突等瞬时错误留待下一次轮询重试
        }
    }

    public int publishDue() {
        return postMapper.publishDue(LocalDateTime.now(clock));
    }
}
