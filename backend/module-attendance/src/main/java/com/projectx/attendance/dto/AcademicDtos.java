package com.projectx.attendance.dto;

import com.projectx.attendance.domain.Assessment;
import com.projectx.attendance.domain.StudentComment;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class AcademicDtos {

    private AcademicDtos() {
    }

    public record AssessmentRequest(
            @NotBlank @Size(max = 120) String examName,
            @NotBlank @Size(max = 80) String subject,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 5, fraction = 2) BigDecimal maxMarks,
            @NotNull @DecimalMin(value = "0") @Digits(integer = 5, fraction = 2) BigDecimal marksObtained,
            @NotNull LocalDate examDate) {
    }

    public record AssessmentResponse(Long id, Long studentId, String examName, String subject, BigDecimal maxMarks,
                                     BigDecimal marksObtained, LocalDate examDate, Long recordedByUserId, Instant createdAt) {
        public static AssessmentResponse from(Assessment a) {
            return new AssessmentResponse(a.getId(), a.getStudentId(), a.getExamName(), a.getSubject(), a.getMaxMarks(),
                    a.getMarksObtained(), a.getExamDate(), a.getRecordedByUserId(), a.getCreatedAt());
        }
    }

    /** {@code sharedWithParent} null means not shared - a teacher has to opt in for a parent to see it. */
    public record CommentRequest(@NotBlank @Size(max = 2000) String text, Boolean sharedWithParent) {
        public CommentRequest(String text) {
            this(text, null);
        }
    }

    public record CommentResponse(Long id, Long studentId, String text, Long authorUserId, String authorEmail, Instant createdAt,
                                  boolean sharedWithParent) {
        public static CommentResponse from(StudentComment c) {
            return new CommentResponse(c.getId(), c.getStudentId(), c.getText(), c.getAuthorUserId(), c.getAuthorEmail(),
                    c.getCreatedAt(), c.isSharedWithParent());
        }
    }

    /** What a parent sees of a teacher comment: no author email or internal ids. */
    public record ParentCommentView(Long id, String text, Instant createdAt) {
        public static ParentCommentView from(StudentComment c) {
            return new ParentCommentView(c.getId(), c.getText(), c.getCreatedAt());
        }
    }

    public record AttendanceDay(LocalDate date, String status) {
    }

    /**
     * A student's attendance over [from, to]: per-day marks (days nobody marked are absent from the list) plus
     * totals. {@code attendancePercent} counts LATE as attended, over marked days only, and is null when nothing
     * was marked in the range.
     */
    public record AttendanceHistory(LocalDate from, LocalDate to, int present, int absent, int late,
                                    Double attendancePercent, java.util.List<AttendanceDay> days) {
    }

    /** The parent app's "School" tab for one child. {@code linked} is false when the school hasn't matched this child to a student record yet. */
    public record ChildSchoolRecord(Long childId, boolean linked, String studentName, String classroomName, String section,
                                    AttendanceHistory attendance, java.util.List<AssessmentResponse> assessments,
                                    java.util.List<ParentCommentView> comments) {
    }
}
