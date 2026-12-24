CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL,
    email text NOT NULL UNIQUE,
    password_hash text NOT NULL,
    role text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT users_name_valid CHECK (
        char_length(name) BETWEEN 1 AND 100 AND name ~ '[^[:space:]]'
    ),
    CONSTRAINT users_email_normalized CHECK (
        char_length(email) BETWEEN 1 AND 254
        AND email = lower(email)
        AND email !~ '[[:space:]]'
    ),
    CONSTRAINT users_password_hash_present CHECK (password_hash ~ '[^[:space:]]'),
    CONSTRAINT users_role_valid CHECK (role IN ('CUSTOMER', 'AGENT', 'ADMIN'))
);
