package com.textbook.loop.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 求购到期任务：每分钟扫一次，过期的求购自动 CLOSED，临近 24 小时到期的发一次提醒。
 * 列表/详情接口也会调用同一段逻辑，定时器停摆时也不会把过期需求展示给用户。
 */
@Component
public class WantExpireTask {

    private static final Logger log = LoggerFactory.getLogger(WantExpireTask.class);

    private final WantService wantService;

    public WantExpireTask(WantService wantService) {
        this.wantService = wantService;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void run() {
        try {
            wantService.sweepExpired();
        } catch (Exception e) {
            log.warn("求购到期扫描失败：{}", e.getMessage());
        }
    }
}
