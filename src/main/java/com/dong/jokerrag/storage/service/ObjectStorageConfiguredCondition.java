package com.dong.jokerrag.storage.service;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/** Inspect presence without evaluating secret contents as an expression. */
public class ObjectStorageConfiguredCondition implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return StringUtils.hasText(context.getEnvironment().getProperty("storage.minio.endpoint"))
                && StringUtils.hasText(context.getEnvironment().getProperty("storage.minio.access-key"))
                && StringUtils.hasText(context.getEnvironment().getProperty("storage.minio.secret-key"));
    }
    public static class Unconfigured extends ObjectStorageConfiguredCondition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return !super.matches(context, metadata);
        }
    }
}
