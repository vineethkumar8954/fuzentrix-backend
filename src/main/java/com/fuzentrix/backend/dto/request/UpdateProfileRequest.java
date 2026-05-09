package com.fuzentrix.backend.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
public class UpdateProfileRequest {

    @Size(max = 255, message = "Full name cannot exceed 255 characters")
    private String fullName;

    @Size(max = 255, message = "Headline cannot exceed 255 characters")
    private String headline;

    @Size(max = 2000, message = "Bio cannot exceed 2000 characters")
    private String bio;

    @Pattern(
            regexp = "^$|^(?:\\+91|91|0)?[6-9]\\d{9}$",
            message = "Mobile number must be a valid 10-digit Indian number, optionally prefixed with +91"
    )
    private String mobileNumber;

    @Size(max = 255, message = "College name cannot exceed 255 characters")
    private String collegeName;

    @Size(max = 255, message = "Degree cannot exceed 255 characters")
    private String degree;

    @Size(max = 100, message = "Branch cannot exceed 100 characters")
    private String branch;

    @Size(max = 50, message = "Semester/Year cannot exceed 50 characters")
    private String semesterOrYear;

    @Size(max = 255, message = "Organization name cannot exceed 255 characters")
    private String organization;

    @Size(max = 100, message = "Designation cannot exceed 100 characters")
    private String designation;

    @Size(max = 255, message = "Expertise area cannot exceed 255 characters")
    private String expertiseArea;

    @Pattern(
            regexp = "^$|^\\d{4}-\\d{2}-\\d{2}$",
            message = "Date of birth must be in YYYY-MM-DD format"
    )
    private String dateOfBirth;

    @Size(max = 30, message = "Gender cannot exceed 30 characters")
    private String gender;

    @Size(max = 255, message = "Location cannot exceed 255 characters")
    private String location;

    @Size(max = 255, message = "LinkedIn URL cannot exceed 255 characters")
    private String linkedinUrl;

    @Size(max = 100, message = "Student / Faculty ID cannot exceed 100 characters")
    private String studentId;

    @Pattern(
            regexp = "^$|^\\d{4}$",
            message = "Graduation year must be a 4-digit year"
    )
    private String graduationYear;

    @Size(max = 100, message = "Experience cannot exceed 100 characters")
    private String experience;

    private Map<String, Object> extendedData;
}
