create table if not exists architect_outbox (
    id uuid primary key,
    destination varchar(249) not null,
    partition_key varchar(500) not null,
    aggregate_id varchar(500) not null,
    aggregate_version bigint not null,
    event_type varchar(500) not null,
    payload bytea not null,
    status varchar(32) not null,
    attempts integer not null default 0,
    available_at timestamptz not null,
    lease_token uuid,
    lease_until timestamptz,
    last_error varchar(2000),
    created_at timestamptz not null,
    published_at timestamptz,
    constraint architect_outbox_status check (status in ('PENDING','IN_FLIGHT','RETRY','PUBLISHED','QUARANTINED')),
    constraint architect_outbox_aggregate_version check (aggregate_version >= 0)
);
create index if not exists architect_outbox_available_idx on architect_outbox(status, available_at, created_at);
create index if not exists architect_outbox_aggregate_idx on architect_outbox(aggregate_id, aggregate_version);

create table if not exists architect_inbox (
    consumer_name varchar(300) not null,
    event_id uuid not null,
    event_type varchar(500) not null,
    correlation_id uuid not null,
    received_at timestamptz not null,
    processed_at timestamptz,
    primary key (consumer_name, event_id)
);
create index if not exists architect_inbox_received_idx on architect_inbox(received_at);

create table if not exists architect_idempotency (
    idempotency_key varchar(200) primary key,
    request_fingerprint varchar(200) not null,
    status varchar(32) not null,
    response_status integer,
    response_content_type varchar(200),
    response_body bytea,
    owner_token uuid,
    lease_until timestamptz,
    created_at timestamptz not null,
    completed_at timestamptz,
    expires_at timestamptz not null,
    constraint architect_idempotency_status check (status in ('IN_PROGRESS','COMPLETED'))
);
create index if not exists architect_idempotency_expiry_idx on architect_idempotency(expires_at);

create table if not exists architect_saga (
    saga_name varchar(300) not null,
    saga_id uuid not null,
    correlation_id uuid not null,
    state varchar(200) not null,
    version bigint not null,
    deadline_at timestamptz,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    primary key (saga_name, saga_id)
);
create index if not exists architect_saga_correlation_idx on architect_saga(correlation_id);
create index if not exists architect_saga_deadline_idx on architect_saga(deadline_at) where deadline_at is not null;

create table if not exists architect_external_operation (
    operation_id uuid primary key,
    operation_type varchar(300) not null,
    idempotency_key varchar(200) not null,
    request_payload bytea not null,
    status varchar(32) not null,
    attempts integer not null default 0,
    next_attempt_at timestamptz not null,
	lease_token uuid,
	lease_until timestamptz,
    correlation_id uuid not null,
    external_reference varchar(500),
    last_error varchar(2000),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    unique (operation_type, idempotency_key),
    constraint architect_external_status check (status in ('PENDING','IN_PROGRESS','SUCCEEDED','RETRYABLE','MANUAL_REVIEW','COMPENSATING','COMPENSATED','FAILED'))
);
create index if not exists architect_external_available_idx on architect_external_operation(status, next_attempt_at, created_at);

create table if not exists architect_reconciliation_case (
    case_id uuid primary key,
    reconciler_name varchar(300) not null,
    subject_key varchar(500) not null,
    status varchar(32) not null,
    reason varchar(2000) not null,
    owner varchar(300),
    created_at timestamptz not null,
    updated_at timestamptz not null,
    resolved_at timestamptz,
    constraint architect_reconciliation_status check (status in ('OPEN','IN_PROGRESS','RESOLVED','IGNORED'))
);
create index if not exists architect_reconciliation_open_idx on architect_reconciliation_case(status, created_at);
