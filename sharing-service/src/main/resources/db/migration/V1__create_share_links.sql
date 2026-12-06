create table share_links (
    id uuid primary key,
    token varchar(1024) not null unique,
    resource_id uuid not null,
    resource_type varchar(20) not null,
    owner_id uuid not null,
    permission varchar(10) not null,
    created_at timestamp with time zone not null,
    expires_at timestamp with time zone
);

create index idx_share_links_owner on share_links (owner_id);
