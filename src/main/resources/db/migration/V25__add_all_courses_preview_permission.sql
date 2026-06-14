INSERT INTO permissions (name) VALUES ('ALL_COURSES_PREVIEW')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.name = 'ALL_COURSES_PREVIEW'
WHERE r.name IN ('ADMIN', 'SUPER_ADMIN')
ON CONFLICT DO NOTHING;
