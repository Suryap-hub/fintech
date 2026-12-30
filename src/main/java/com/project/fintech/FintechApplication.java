package com.project.fintech;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FintechApplication {

    public static void main(String[] args) {
        // All server-side times are UTC (clients convert for display). This also avoids PostgreSQL rejecting
        // legacy zone names such as "Asia/Calcutta" that some JVMs (e.g. on Windows) report by default.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(FintechApplication.class, args);
    }
}
