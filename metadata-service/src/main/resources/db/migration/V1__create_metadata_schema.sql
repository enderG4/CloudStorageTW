create table folders (
    id uuid primary key,
    name varchar(255) not null,
    parent_id uuid references folders (id) on delete cascade,
    owner_id uuid not null,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null,
    deleted_at timestamp with time zone
);

create index idx_folders_owner_parent on folders (owner_id, parent_id);
create index idx_folders_deleted on folders (deleted_at);

create table file_entries (
    id uuid primary key,
    name varchar(255) not null,
    folder_id uuid references folders (id) on delete cascade,
    owner_id uuid not null,
    created_by uuid not null,
    content_id uuid not null,
    content_type varchar(150) not null,
    size_bytes bigint not null,
    checksum varchar(64) not null,
    current_version int not null default 1,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null,
    deleted_at timestamp with time zone
);

create index idx_files_owner_folder on file_entries (owner_id, folder_id);
create index idx_files_deleted on file_entries (deleted_at);

create table file_versions (
    id uuid primary key,
    file_id uuid not null references file_entries (id) on delete cascade,
    version_number int not null,
    content_id uuid not null,
    content_type varchar(150) not null,
    size_bytes bigint not null,
    checksum varchar(64) not null,
    created_by uuid not null,
    created_at timestamp with time zone not null
);

create unique index uk_file_versions_number on file_versions (file_id, version_number);
