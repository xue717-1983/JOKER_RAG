package com.dong.jokerrag.qa.service;

import com.dong.jokerrag.common.exception.BusinessException;
import com.dong.jokerrag.groupmembership.service.GroupMembershipService;
import com.dong.jokerrag.identity.service.CurrentUserService;
import com.dong.jokerrag.qa.model.vo.AskQuestionResponse;
import com.dong.jokerrag.qa.model.vo.QaHistoryDetail;
import com.dong.jokerrag.qa.model.vo.QaHistoryItem;
import com.dong.jokerrag.qa.model.vo.QaHistoryPage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

@Service
public class QaHistoryService {
    private static final int PAGE_SIZE = 20;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final CurrentUserService currentUserService;
    private final GroupMembershipService membershipService;

    public QaHistoryService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper,
                            CurrentUserService currentUserService, GroupMembershipService membershipService) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.currentUserService = currentUserService;
        this.membershipService = membershipService;
    }

    // Called only after a completed QA result. No transaction is held across model invocation.
    public Long save(Long userId, Long groupId, String question, AskQuestionResponse result) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("问答历史序列化失败", exception);
        }
        // Recheck access after the potentially long model call. Never save under another user's ID.
        var ids = jdbcTemplate.query("""
                insert into qa_history(user_id, group_id, question, response)
                select ?, ?, ?, cast(? as jsonb)
                where exists (
                    select 1 from group_memberships gm join groups g on g.id = gm.group_id
                    where gm.user_id = ? and gm.group_id = ? and g.status = 'ACTIVE'
                )
                returning id
                """, (rs, row) -> rs.getLong("id"), userId, groupId, question.trim(), payload, userId, groupId);
        if (ids.isEmpty()) throw new BusinessException("当前用户不是目标群组成员");
        return ids.getFirst();
    }

    public QaHistoryPage list(HttpServletRequest request, Long groupId, Long beforeId) {
        Long userId = currentUserService.requireBusinessUser(request).userId();
        membershipService.requireGroupReadable(request, groupId);
        if (beforeId != null && beforeId <= 0) throw new BusinessException("历史记录游标非法");
        var items = jdbcTemplate.query("""
                select id, group_id, question, (response->>'answered')::boolean as answered, created_at
                from qa_history
                where user_id = ? and group_id = ? and id < ?
                order by id desc limit ?
                """, (rs, row) -> new QaHistoryItem(rs.getLong("id"), rs.getLong("group_id"),
                rs.getString("question"), rs.getBoolean("answered"), rs.getObject("created_at", OffsetDateTime.class)),
                userId, groupId, beforeId == null ? Long.MAX_VALUE : beforeId, PAGE_SIZE + 1);
        boolean hasMore = items.size() > PAGE_SIZE;
        return new QaHistoryPage(items.stream().limit(PAGE_SIZE).toList(), hasMore);
    }

    public QaHistoryDetail detail(HttpServletRequest request, Long historyId) {
        Long userId = currentUserService.requireBusinessUser(request).userId();
        var rows = jdbcTemplate.query("""
                select h.id, h.group_id, h.question, h.response::text, h.created_at
                from qa_history h
                join group_memberships gm on gm.group_id = h.group_id and gm.user_id = h.user_id
                join groups g on g.id = h.group_id and g.status = 'ACTIVE'
                where h.id = ? and h.user_id = ?
                """, (rs, row) -> new QaHistoryDetail(rs.getLong("id"), rs.getLong("group_id"),
                rs.getString("question"), parseResponse(rs.getString("response")),
                rs.getObject("created_at", OffsetDateTime.class)), historyId, userId);
        if (rows.isEmpty()) throw new BusinessException("历史记录不存在或无权访问");
        return rows.getFirst();
    }

    public void delete(HttpServletRequest request, Long historyId) {
        Long userId = currentUserService.requireBusinessUser(request).userId();
        // Owners may delete their own record even after leaving a group, but cannot read it.
        if (jdbcTemplate.update("delete from qa_history where id = ? and user_id = ?", historyId, userId) == 0) {
            throw new BusinessException("历史记录不存在或无权访问");
        }
    }

    private AskQuestionResponse parseResponse(String json) {
        try {
            return objectMapper.readValue(json, AskQuestionResponse.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("问答历史读取失败", exception);
        }
    }
}
