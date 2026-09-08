package com.swiftmove;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class SwiftMoveApplication {
    public static void main(String[] args) {
        SpringApplication.run(SwiftMoveApplication.class, args);
    }
}
