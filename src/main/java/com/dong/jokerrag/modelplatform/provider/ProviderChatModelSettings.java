package com.dong.jokerrag.modelplatform.provider;

import com.dong.jokerrag.modelplatform.model.enums.ProviderType;
import java.time.Duration;
import java.util.Map;

record ProviderChatModelSettings(
        ProviderType providerType,
        String baseUrl,
        String apiKey,
        String modelName,
        Map<String, Object> options,
        Duration transportDeadline) {
    @Override
    public String toString() {
        return "ProviderChatModelSettings{providerType=" + providerType + ", baseUrl='" + baseUrl
                + "', modelName='" + modelName + "', optionKeys=" + options.keySet()
                + ", transportDeadline=" + transportDeadline + "}";
    }
}
