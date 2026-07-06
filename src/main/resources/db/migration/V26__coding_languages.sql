CREATE TABLE IF NOT EXISTS coding_languages (
    id                      BIGSERIAL    PRIMARY KEY,
    name                    VARCHAR(100) NOT NULL,
    identifier              VARCHAR(50)  NOT NULL UNIQUE,
    judge0_language_id      INTEGER      NOT NULL,
    file_extension          VARCHAR(10)  NOT NULL,
    default_time_limit_ms   INTEGER      NOT NULL DEFAULT 2000,
    default_memory_limit_mb INTEGER      NOT NULL DEFAULT 256,
    is_active               BOOLEAN      NOT NULL DEFAULT true,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO coding_languages (name, identifier, judge0_language_id, file_extension, default_time_limit_ms, default_memory_limit_mb)
VALUES
    ('Python 3',   'python3', 71, 'py',   3000, 256),
    ('JavaScript', 'nodejs',  63, 'js',   3000, 256),
    ('Java',       'java21',  62, 'java', 5000, 512),
    ('C',          'c_gcc',   50, 'c',    3000, 256),
    ('C++17',      'cpp17',   54, 'cpp',  3000, 256),
    ('Go',         'golang',  60, 'go',   3000, 256),
    ('Rust',       'rust',    73, 'rs',   5000, 256)
ON CONFLICT (identifier) DO NOTHING;
