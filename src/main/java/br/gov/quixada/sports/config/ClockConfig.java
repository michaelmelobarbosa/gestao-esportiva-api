package br.gov.quixada.sports.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class ClockConfig {

    public static final ZoneId APP_ZONE = ZoneId.of("America/Fortaleza");

    @Bean
    public Clock clock() {
        return Clock.system(APP_ZONE);
    }
}
