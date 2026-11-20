package com.dong.jokerrag.auth.config;

import com.dong.jokerrag.auth.service.PasswordHasher;
import com.dong.jokerrag.common.enums.SystemRole;
import com.dong.jokerrag.common.enums.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Explicit first-run development bootstrap. Existing users, roles and passwords are never changed.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "jokerrag.dev-admin", name = "enabled", havingValue = "true")
public class DevAdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevAdminInitializer.class);

    private final JdbcTemplate jdbcTemplate;
    private final PasswordHasher passwordHasher;
    private final String username;
    private final String email;
    private final String displayName;
    private final String password;
    private final String userCode;

    public DevAdminInitializer(
            JdbcTemplate jdbcTemplate,
            PasswordHasher passwordHasher,
            @Value("${jokerrag.dev-admin.username:admin}") String username,
            @Value("${jokerrag.dev-admin.email:admin@example.invalid}") String email,
            @Value("${jokerrag.dev-admin.display-name:开发环境管理员}") String displayName,
            @Value("${jokerrag.dev-admin.password:}") String password,
            @Value("${jokerrag.dev-admin.user-code:admin}") String userCode
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordHasher = passwordHasher;
        this.username = username.trim();
        this.email = email.trim();
        this.displayName = displayName.trim();
        this.password = password;
        this.userCode = userCode.trim();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Long userId = jdbcTemplate.query(
                "select id from users where username = ? order by id limit 1",
                resultSet -> resultSet.next() ? resultSet.getLong("id") : null,
                username
        );
        if (userId == null) {
            if (password == null || password.length() < 8
                    || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
                    || !password.codePoints().anyMatch(Character::isLetter)
                    || !password.codePoints().anyMatch(Character::isDigit)) {
                throw new IllegalStateException("Set a valid JOKER_RAG_DEV_ADMIN_PASSWORD before enabling administrator bootstrap");
            }
            jdbcTemplate.update(
                    """
                    insert into users (
                        user_code, username, email, display_name, password_hash,
                        system_role, status, must_change_password, created_at, updated_at
                    ) values (?, ?, ?, ?, ?, ?, ?, ?, now(), now())
                    """,
                    userCode,
                    username,
                    email,
                    displayName,
                    passwordHasher.hash(password),
                    SystemRole.ADMIN.name(),
                    UserStatus.ACTIVE.name(),
                    true
            );
            log.info("Dev admin initialized. username={}", username);
            return;
        }
        log.info("Administrator bootstrap skipped: configured username already exists");
    }
}
