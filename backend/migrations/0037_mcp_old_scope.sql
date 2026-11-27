-- Assistants connected before they asked for the public API's scopes
-- (2026-11-27): /mcp refuses their tokens, so their connections end and
-- the assistant connects again.
delete from oauth_grants
where resource like '%/mcp' and 'flights:read' = any (scopes);
