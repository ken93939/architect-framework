create table ticket_reservation (
    ticket_id uuid primary key,
    customer_id varchar(200) not null,
    seat_id varchar(100) not null unique,
    status varchar(32) not null,
    version bigint not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    constraint ticket_status check (status in ('RESERVED','CONFIRMED','CANCELLED'))
);
