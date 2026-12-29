package com.roamcattery.blog.post;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(0)
public class DirectoryInitializer implements ApplicationRunner {

    private final DirectoryService directoryService;

    public DirectoryInitializer(DirectoryService directoryService) {
        this.directoryService = directoryService;
    }

    @Override
    public void run(ApplicationArguments args) {
        directoryService.backfillFromPosts();
    }
}
