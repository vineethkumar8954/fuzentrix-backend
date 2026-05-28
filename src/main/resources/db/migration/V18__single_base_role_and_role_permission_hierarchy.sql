-- Normalize the local RBAC model to one base role per user.
-- If any user has multiple roles, keep the strongest base role.
WITH ranked_roles AS (
    SELECT
        ur.user_id,
        ur.role_id,
        ROW_NUMBER() OVER (
            PARTITION BY ur.user_id
            ORDER BY
                CASE r.name
                    WHEN 'SUPER_ADMIN' THEN 1
                    WHEN 'ADMIN' THEN 2
                    WHEN 'INSTRUCTOR' THEN 3
                    WHEN 'STUDENT' THEN 4
                    ELSE 99
                END,
                r.id
        ) AS role_rank
    FROM user_roles ur
    JOIN roles r ON r.id = ur.role_id
)
DELETE FROM user_roles ur
USING ranked_roles rr
WHERE ur.user_id = rr.user_id
  AND ur.role_id = rr.role_id
  AND rr.role_rank > 1;

CREATE UNIQUE INDEX IF NOT EXISTS idx_user_roles_one_role_per_user
    ON user_roles (user_id);

-- Ensure base roles include lower-level capabilities through permissions,
-- so users do not need stacked roles such as STUDENT + ADMIN.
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
