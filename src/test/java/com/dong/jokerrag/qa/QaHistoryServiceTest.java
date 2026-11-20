package com.dong.jokerrag.qa;

import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.common.exception.ForbiddenException;
import com.dong.jokerrag.groupmembership.service.GroupMembershipService;
import com.dong.jokerrag.identity.service.CurrentUserService;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;
import com.dong.jokerrag.qa.service.QaHistoryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Uses a private PostgreSQL schema; no application records are modified. */
class QaHistoryServiceTest {
    private static final String SCHEMA = "qa_history_test_" + UUID.randomUUID().toString().replace("-", "");
    private static JdbcTemplate adminJdbc;
    private static JdbcTemplate jdbc;
    private QaHistoryService service;
    private CurrentUserService currentUser;
    private GroupMembershipService membership;
    private HttpServletRequest request;

    @BeforeAll
    static void createSchema() throws Exception {
        String url = System.getenv().getOrDefault("QA_TEST_DB_URL", "jdbc:postgresql://localhost:5433/joker_rag");
        var admin = new DriverManagerDataSource(url, "root", "123456");
        adminJdbc = new JdbcTemplate(admin);
        adminJdbc.execute("create schema " + SCHEMA);
        var dataSource = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA, "root", "123456");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("create table users(id bigint primary key)");
        jdbc.execute("create table groups(id bigint primary key, status varchar(32) not null)");
        jdbc.execute("create table group_memberships(user_id bigint, group_id bigint, unique(user_id,group_id))");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V18__create_qa_history.sql"));
        }
    }

    @AfterAll
    static void dropSchema() {
        if (adminJdbc != null) adminJdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    @BeforeEach
    void prepare() {
        jdbc.execute("truncate qa_history, group_memberships, groups, users restart identity cascade");
        jdbc.update("insert into users values (7),(8)");
        jdbc.update("insert into groups values (2001,'ACTIVE'),(2002,'ACTIVE')");
        jdbc.update("insert into group_memberships values (7,2001),(8,2001),(7,2002)");
        currentUser = mock(CurrentUserService.class);
        membership = mock(GroupMembershipService.class);
        request = mock(HttpServletRequest.class);
        when(currentUser.requireBusinessUser(request)).thenReturn(new CurrentUserService.CurrentUser(7L, "u7", "用户甲"));
        service = new QaHistoryService(jdbc, new ObjectMapper().findAndRegisterModules(), currentUser, membership);
    }

    @Test
    void persistsAnswerAndCitationSnapshotAndSurvivesServiceRecreation() {
        var citation = new AskQuestionResponse.Citation(11L, 31L, 0, "部署.md", 0.91, "向量维度为 512");
        var answer = AskQuestionResponse.answered("使用 512 维向量", List.of(citation));
        Long id = service.save(7L, 2001L, "  向量维度是多少？  ", answer);
        var reloaded = new QaHistoryService(jdbc, new ObjectMapper().findAndRegisterModules(), currentUser, membership);
        var detail = reloaded.detail(request, id);
        assertThat(detail.question()).isEqualTo("向量维度是多少？");
        assertThat(detail.result()).isEqualTo(answer);
        assertThat(detail.createdAt()).isNotNull();
        assertThat(reloaded.list(request, 2001L, null).items()).extracting("historyId").containsExactly(id);
        verify(membership).requireGroupReadable(request, 2001L);
    }

    @Test
    void pagesNewestFirstWithoutDuplicatesAndSeparatesUsersAndGroups() {
        var answer = AskQuestionResponse.answered("回答", List.of());
        for (int i = 0; i < 25; i++) service.save(7L, 2001L, "问题" + i, answer);
        service.save(8L, 2001L, "另一个用户的问题", answer);
        service.save(7L, 2002L, "另一个知识库的问题", answer);
        var first = service.list(request, 2001L, null);
        assertThat(first.items()).hasSize(20);
        assertThat(first.hasMore()).isTrue();
        assertThat(first.items().getFirst().question()).isEqualTo("问题24");
        var next = service.list(request, 2001L, first.items().getLast().historyId());
        assertThat(next.items()).hasSize(5);
        assertThat(next.hasMore()).isFalse();
        assertThat(next.items()).extracting("question").containsExactly("问题4", "问题3", "问题2", "问题1", "问题0");
        assertThat(service.list(request, 2002L, null).items()).hasSize(1);
    }

    @Test
    void cannotReadOrDeleteAnotherUsersHistoryEvenInSameGroup() {
        Long id = service.save(8L, 2001L, "私有问题", AskQuestionResponse.answered("私有回答", List.of()));
        assertThatThrownBy(() -> service.detail(request, id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.delete(request, id)).isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("select count(*) from qa_history", Integer.class)).isEqualTo(1);
    }

    @Test
    void leavingOrDisablingGroupRevokesHistoryReadAndSaveButAllowsOwnerDeletion() {
        Long id = service.save(7L, 2001L, "旧问题", AskQuestionResponse.answered("旧回答", List.of()));
        jdbc.update("delete from group_memberships where user_id=7 and group_id=2001");
        assertThatThrownBy(() -> service.detail(request, id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.save(7L, 2001L, "新问题", AskQuestionResponse.answered("回答", List.of())))
                .isInstanceOf(BusinessException.class);
        service.delete(request, id);
        jdbc.update("update groups set status='DISABLED' where id=2002");
        assertThatThrownBy(() -> service.save(7L, 2002L, "新问题", AskQuestionResponse.answered("回答", List.of())))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("select count(*) from qa_history", Integer.class)).isZero();
    }

    @Test
    void savesRefusalsAndDeletionRemovesHistory() {
        var refusal = AskQuestionResponse.unanswered("INSUFFICIENT_EVIDENCE", "证据不足", List.of());
        Long id = service.save(7L, 2001L, "无法回答的问题", refusal);
        assertThat(service.detail(request, id).result()).isEqualTo(refusal);
        assertThat(service.list(request, 2001L, null).items().getFirst().answered()).isFalse();
        service.delete(request, id);
        assertThat(service.list(request, 2001L, null).items()).isEmpty();
    }

    @Test
    void validatesMembershipCursorAndBusinessIdentity() {
        doThrow(new BusinessException("无组权限")).when(membership).requireGroupReadable(request, 2001L);
        assertThatThrownBy(() -> service.list(request, 2001L, null)).isInstanceOf(BusinessException.class).hasMessage("无组权限");
        assertThatThrownBy(() -> service.list(request, 2002L, -1L)).isInstanceOf(BusinessException.class);
        when(currentUser.requireBusinessUser(request)).thenThrow(new ForbiddenException("系统管理员不能访问普通业务区"));
        assertThatThrownBy(() -> service.list(request, 2002L, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.detail(request, 1L)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.delete(request, 1L)).isInstanceOf(ForbiddenException.class);
    }
}
