package com.gb28181.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 信创自研 GB/T 28181 (2016/2022) 国标视频平台启动入口
 */
@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.gb28181")
public class GbPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(GbPlatformApplication.class, args);
    }
}
