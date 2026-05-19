-- Seed permissions used by API guards and map them to default roles.
INSERT INTO permissions (name) VALUES
('COURSE_ACCESS'),
('VIEW_COURSE'),
('COURSE_MANAGE'),
('COURSE_PUBLISH'),
('COURSE_REVIEW'),
('COURSE_DELETE'),
('ENROLLMENT_MANAGE'),
('USER_MANAGE'),
('ROLE_MANAGE')
ON CONFLICT (name) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.name IN ('COURSE_ACCESS', 'VIEW_COURSE')
WHERE r.name = 'STUDENT'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.name IN (
    'COURSE_ACCESS',
    'VIEW_COURSE',
    'COURSE_MANAGE',
    'COURSE_PUBLISH'
)
WHERE r.name = 'INSTRUCTOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.name IN (
    'COURSE_ACCESS',
    'VIEW_COURSE',
    'COURSE_MANAGE',
    'COURSE_PUBLISH',
    'COURSE_REVIEW',
    'ENROLLMENT_MANAGE'
)
WHERE r.name = 'ADMIN'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.name IN (
    'COURSE_ACCESS',
    'VIEW_COURSE',
    'COURSE_MANAGE',
    'COURSE_PUBLISH',
    'COURSE_REVIEW',
    'COURSE_DELETE',
    'ENROLLMENT_MANAGE',
    'USER_MANAGE',
    'ROLE_MANAGE'
)
WHERE r.name = 'SUPER_ADMIN'
ON CONFLICT DO NOTHING;
