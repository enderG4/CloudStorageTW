create table stored_objects (
    id uuid primary key,
    object_key varchar(255) not null unique,
    original_filename varchar(255) not null,
    content_type varchar(150) not null,
    size_bytes bigint not null,
    checksum varchar(64) not null,
    owner_id uuid not null,
    created_at timestamp with time zone not null
);

create index idx_stored_objects_owner on stored_objects (owner_id);
