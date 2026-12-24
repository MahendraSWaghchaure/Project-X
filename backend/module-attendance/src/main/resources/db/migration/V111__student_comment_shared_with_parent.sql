-- Parents can now read their child's teacher comments (ParentSchoolRecordService), but only the
-- ones a teacher explicitly shares. Every comment written before this existed was written for
-- staff eyes only, so existing rows stay private (FALSE); new comments choose per comment.
ALTER TABLE student_comments ADD COLUMN shared_with_parent BOOLEAN NOT NULL DEFAULT FALSE;
