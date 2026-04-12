package com.crydera.sidecar.tron;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TronSidecarApplication {
    public static void main(String[] args) {
        SpringApplication.run(TronSidecarApplication.class, args);
    }
}
