-- Update sections and items to remove PENDING_CREATE
UPDATE course_sections SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';
UPDATE section_items SET status = 'DRAFT' WHERE status = 'PENDING_CREATE';
