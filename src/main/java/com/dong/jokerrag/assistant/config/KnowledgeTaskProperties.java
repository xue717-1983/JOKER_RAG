package com.dong.jokerrag.assistant.config;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@Validated
@ConfigurationProperties(prefix="jokerrag.knowledge-task")
public class KnowledgeTaskProperties {
    @Min(1) @Max(30) private int maxModelCalls=10;
    @Min(1) @Max(30) private int maxToolCalls=12;
    @Min(1000) @Max(1000000) private long maxEstimatedTokens=80000;
    @Min(1) @Max(600) private int timeoutSeconds=180;
    public int getMaxModelCalls(){return maxModelCalls;}
    public void setMaxModelCalls(int value){maxModelCalls=value;}
    public int getMaxToolCalls(){return maxToolCalls;}
    public void setMaxToolCalls(int value){maxToolCalls=value;}
    public long getMaxEstimatedTokens(){return maxEstimatedTokens;}
    public void setMaxEstimatedTokens(long value){maxEstimatedTokens=value;}
    public int getTimeoutSeconds(){return timeoutSeconds;}
    public void setTimeoutSeconds(int value){timeoutSeconds=value;}
}
