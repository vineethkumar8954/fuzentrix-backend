-- Update any existing PENDING_CREATE records to DRAFT
UPDATE courses SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';

-- Update related statuses in review and revision logs
UPDATE review_logs SET previous_status = 'DRAFT' WHERE previous_status = 'PENDING_CREATE';
UPDATE review_logs SET new_status = 'DRAFT' WHERE new_status = 'PENDING_CREATE';
UPDATE item_revisions SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';

-- Update sections and items to remove PENDING_CREATE
UPDATE course_sections SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';
UPDATE section_items SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';