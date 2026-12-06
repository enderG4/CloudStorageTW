create table users (
    id uuid primary key,
    email varchar(255) not null unique,
    username varchar(64) not null unique,
    display_name varchar(120) not null,
    password_hash varchar(255) not null,
    role varchar(20) not null,
    enabled boolean not null default true,
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);
