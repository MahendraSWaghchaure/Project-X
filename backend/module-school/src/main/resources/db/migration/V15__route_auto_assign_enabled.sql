-- Opt-out flag for ChildService.autoAssignRoute (see Route.autoAssignEnabled): a route created
-- without explicit zone bounds previously became an unbounded [0, infinity) auto-assign catch-all
-- with no way to mark it manual-stops-only (QA BUG-05). Default true keeps every existing route's
-- current behavior unchanged.
ALTER TABLE routes ADD COLUMN auto_assign_enabled BOOLEAN NOT NULL DEFAULT TRUE;
