create table assistant_task_runs (
    id varchar(36) primary key,
    user_id bigint not null references users(id),
    session_id bigint not null references assistant_sessions(id) on delete cascade,
    group_id bigint not null references groups(id),
    request_id varchar(128) not null,
    status varchar(32) not null default 'RUNNING',
    error_code varchar(64),
    model_calls integer not null default 0,
    tool_calls integer not null default 0,
    estimated_tokens bigint not null default 0,
    max_model_calls integer not null,
    max_tool_calls integer not null,
    max_estimated_tokens bigint not null,
    steps jsonb not null default '[]',
    deadline_at timestamp not null,
    created_at timestamp not null default current_timestamp,
    finished_at timestamp,
    unique(user_id,request_id),
    check (status in ('RUNNING','COMPLETED','CANCELLED','TIMED_OUT','BUDGET_EXCEEDED','FAILED'))
);
create index idx_assistant_task_runs_session on assistant_task_runs(user_id,session_id,created_at desc);
create table assistant_task_cancellations (
    user_id bigint not null references users(id),
    request_id varchar(128) not null,
    created_at timestamp not null default current_timestamp,
    primary key(user_id,request_id)
);
alter table assistant_reports add column task_id varchar(36) references assistant_task_runs(id) on delete set null;
alter table assistant_reports add column published_document_id bigint references documents(id);
alter table assistant_reports add column published_at timestamp;
create unique index uk_assistant_reports_task on assistant_reports(task_id) where task_id is not null;
create table assistant_report_approvals (
    id varchar(36) primary key,
    report_id varchar(36) not null references assistant_reports(id) on delete cascade,
    user_id bigint not null references users(id),
    content_hash varchar(64) not null,
    expires_at timestamp not null,
    status varchar(20) not null default 'PENDING',
    document_id bigint references documents(id),
    created_at timestamp not null default current_timestamp,
    check (status in ('PENDING','APPROVED','REJECTED'))
);
