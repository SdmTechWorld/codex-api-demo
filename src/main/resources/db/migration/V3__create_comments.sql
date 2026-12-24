CREATE TABLE comments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id uuid NOT NULL REFERENCES tickets(id) ON DELETE CASCADE,
    author_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    content text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT comments_content_valid CHECK (
        char_length(content) BETWEEN 1 AND 2000 AND content ~ '[^[:space:]]'
    )
);

CREATE INDEX comments_ticket_created_idx ON comments (ticket_id, created_at, id);
