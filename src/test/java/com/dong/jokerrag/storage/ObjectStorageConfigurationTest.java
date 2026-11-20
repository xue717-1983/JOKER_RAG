package com.dong.jokerrag.storage;

import com.dong.jokerrag.storage.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;

class ObjectStorageConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MinioStorageService.class, MissingObjectStorageService.class);

    @Test void shouldChooseOnlyFallbackWhenCredentialsAreEmpty() {
        runner.withPropertyValues("storage.minio.endpoint=http://localhost:9000", "storage.minio.access-key=", "storage.minio.secret-key=")
                .run(context -> {
                    assertThat(context).hasSingleBean(ObjectStorageService.class);
                    assertThat(context.getBean(ObjectStorageService.class)).isInstanceOf(MissingObjectStorageService.class);
                });
    }
    @Test void shouldChooseOnlyConfiguredStorageWithCompleteCredentials() {
        runner.withPropertyValues("storage.minio.endpoint=http://localhost:9000", "storage.minio.access-key=test-access", "storage.minio.secret-key=test-only-secret-value")
                .run(context -> {
                    assertThat(context).hasSingleBean(ObjectStorageService.class);
                    assertThat(context.getBean(ObjectStorageService.class)).isInstanceOf(MinioStorageService.class);
                });
    }
    @Test void shouldNotInterpretCredentialTextAsAnExpression() {
        runner.withPropertyValues("storage.minio.endpoint=http://localhost:9000", "storage.minio.access-key=", "storage.minio.secret-key=literal'#{not-code}")
                .run(context -> {
                    assertThat(context).hasSingleBean(ObjectStorageService.class);
                    assertThat(context.getBean(ObjectStorageService.class)).isInstanceOf(MissingObjectStorageService.class);
                });
    }
}
