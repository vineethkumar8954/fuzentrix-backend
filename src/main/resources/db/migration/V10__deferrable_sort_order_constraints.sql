
-- course_sections
ALTER TABLE course_sections
    DROP CONSTRAINT uq_csections_course_sort;
ALTER TABLE course_sections
    ADD CONSTRAINT uq_csections_course_sort
    UNIQUE (course_id, sort_order) DEFERRABLE INITIALLY DEFERRED;

-- section_items
ALTER TABLE section_items
    DROP CONSTRAINT uq_sitems_section_sort;
ALTER TABLE section_items
    ADD CONSTRAINT uq_sitems_section_sort
    UNIQUE (section_id, sort_order) DEFERRABLE INITIALLY DEFERRED;

-- quiz_questions — no unique constraint existed; add one now with the same semantics
ALTER TABLE quiz_questions
    ADD CONSTRAINT uq_qqestions_quiz_sort
    UNIQUE (quiz_id, sort_order) DEFERRABLE INITIALLY DEFERRED;
