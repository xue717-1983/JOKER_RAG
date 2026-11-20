package com.dong.jokerrag.modelplatform.provider;

import com.dong.jokerrag.modelplatform.model.enums.ProviderType;
import java.util.List;

public record ProviderConnectionSchema(
        ProviderType providerType, String defaultBaseUrl, List<ProviderFieldSchema> fields) {
    public ProviderConnectionSchema {
        fields = List.copyOf(fields);
    }
}
