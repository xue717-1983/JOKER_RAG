package com.dong.jokerrag;

import com.dong.jokerrag.ingestion.transformer.ChunkingProperties;
import com.dong.jokerrag.modelplatform.config.ModelRuntimeProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableConfigurationProperties({ChunkingProperties.class, ModelRuntimeProperties.class})
@EnableAsync
@EnableRetry
public class JokerRagApplication {

    public static void main(String[] args) {
        SpringApplication.run(JokerRagApplication.class, args);
    }
}
