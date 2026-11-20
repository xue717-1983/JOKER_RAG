package com.dong.jokerrag.auth;

import com.dong.jokerrag.auth.config.DevAdminInitializer;
import com.dong.jokerrag.auth.service.PasswordHasher;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class DevAdminInitializerTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PasswordHasher hasher = mock(PasswordHasher.class);

    private DevAdminInitializer initializer(String password) {
        return new DevAdminInitializer(jdbc, hasher, "admin", "admin@example.invalid", "Administrator", password, "admin");
    }
    @Test void shouldLeaveExistingAccountPasswordAndRoleUntouched() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<ResultSetExtractor<Long>>any(), eq("admin"))).thenReturn(1L);
        initializer("").run(null);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verifyNoInteractions(hasher);
    }
    @Test void shouldRejectMissingPasswordBeforeCreatingAccount() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<ResultSetExtractor<Long>>any(), eq("admin"))).thenReturn(null);
        assertThatThrownBy(() -> initializer("").run(null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JOKER_RAG_DEV_ADMIN_PASSWORD");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verifyNoInteractions(hasher);
    }
    @Test void shouldCreateAnExplicitlyConfiguredAdministratorRequiringPasswordChange() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<ResultSetExtractor<Long>>any(), eq("admin"))).thenReturn(null);
        when(hasher.hash("TestOnly123!")).thenReturn("test-hash");
        initializer("TestOnly123!").run(null);
        verify(jdbc).update(contains("insert into users"), eq("admin"), eq("admin"), eq("admin@example.invalid"),
                eq("Administrator"), eq("test-hash"), eq("ADMIN"), eq("ACTIVE"), eq(true));
    }
}
