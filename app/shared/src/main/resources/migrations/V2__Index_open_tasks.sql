CREATE INDEX CONCURRENTLY tasks_open_idx ON tasks (id) WHERE NOT done;
