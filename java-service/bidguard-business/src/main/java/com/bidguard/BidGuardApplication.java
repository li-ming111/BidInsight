package com.bidguard;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.bidguard.**.mapper")
public class BidGuardApplication {
    public static void main(String[] args) {
        SpringApplication.run(BidGuardApplication.class, args);
    }
}
