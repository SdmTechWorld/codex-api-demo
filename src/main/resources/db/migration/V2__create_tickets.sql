CREATE TABLE tickets (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title text NOT NULL,
    description text NOT NULL,
    status text NOT NULL DEFAULT 'OPEN',
    priority text NOT NULL DEFAULT 'MEDIUM',
    created_by uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    assigned_to uuid REFERENCES users(id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT tickets_title_valid CHECK (
        char_length(title) BETWEEN 1 AND 150 AND title ~ '[^[:space:]]'
    ),
    CONSTRAINT tickets_description_valid CHECK (
        char_length(description) BETWEEN 1 AND 5000 AND description ~ '[^[:space:]]'
    ),
    CONSTRAINT tickets_status_valid CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    CONSTRAINT tickets_priority_valid CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL'))
);

CREATE INDEX tickets_creator_created_idx ON tickets (created_by, created_at DESC, id);
CREATE INDEX tickets_assignee_status_idx ON tickets (assigned_to, status);
CREATE INDEX tickets_status_priority_idx ON tickets (status, priority);

CREATE FUNCTION touch_ticket() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := clock_timestamp();
    RETURN NEW;
END;
$$;

CREATE TRIGGER tickets_touch_on_change
BEFORE UPDATE ON tickets
FOR EACH ROW WHEN (OLD.* IS DISTINCT FROM NEW.*)
EXECUTE FUNCTION touch_ticket();
