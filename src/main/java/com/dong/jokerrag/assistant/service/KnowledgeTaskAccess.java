package com.dong.jokerrag.assistant.service;

import com.dong.jokerrag.common.exception.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class KnowledgeTaskAccess {
    private final JdbcTemplate jdbc;
    public KnowledgeTaskAccess(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void requireScope(Long userId, Long sessionId, Long groupId) {
        Integer count=jdbc.queryForObject("""
            select count(*) from assistant_sessions s
            join users u on u.id=s.user_id
            join group_memberships gm on gm.user_id=u.id and gm.group_id=?
            join groups g on g.id=gm.group_id
            where s.id=? and s.user_id=? and s.status<>'DELETED'
              and u.status='ACTIVE' and u.system_role='USER' and g.status='ACTIVE'
            """,Integer.class,groupId,sessionId,userId);
        if(count==null || count==0) throw new BusinessException("当前会话或知识库无访问权限");
    }
}
