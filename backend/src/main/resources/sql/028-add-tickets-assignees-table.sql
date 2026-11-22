CREATE TABLE support.tickets_assignees (
    ticket_id BIGINT PRIMARY KEY REFERENCES support.tickets (id) ON UPDATE CASCADE ON DELETE CASCADE,
    user_id VARCHAR(36) NOT NULL REFERENCES support.users (id) ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE INDEX idx_tickets_assignees_user_id ON support.tickets_assignees (user_id);

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE support.tickets_assignees TO apps;
