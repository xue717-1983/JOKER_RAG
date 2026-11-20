alter table assistant_messages drop constraint ck_assistant_messages_tool_mode;
alter table assistant_messages add constraint ck_assistant_messages_tool_mode
    check (tool_mode is null or tool_mode in ('CHAT', 'KB_SEARCH', 'AGENT'));
alter table assistant_messages drop constraint ck_assistant_messages_group_scope;
alter table assistant_messages add constraint ck_assistant_messages_group_scope
    check (group_id is null or tool_mode in ('KB_SEARCH', 'AGENT'));

create table assistant_reports (
    id varchar(36) primary key,
    user_id bigint not null references users(id),
    session_id bigint not null references assistant_sessions(id) on delete cascade,
    group_id bigint not null references groups(id),
    title varchar(120) not null,
    markdown text not null,
    citations jsonb not null,
    created_at timestamp not null default current_timestamp
);
create index idx_assistant_reports_user_session on assistant_reports(user_id, session_id, created_at desc);
