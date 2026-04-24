ALTER TABLE user_profiles
ADD COLUMN branch VARCHAR(100),
ADD COLUMN semester_or_year VARCHAR(50),
ADD COLUMN organization VARCHAR(255),
ADD COLUMN designation VARCHAR(100),
ADD COLUMN expertise_area VARCHAR(255);
