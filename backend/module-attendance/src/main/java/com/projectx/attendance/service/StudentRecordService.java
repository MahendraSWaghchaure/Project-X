package com.projectx.attendance.service;

import com.projectx.attendance.domain.Classroom;
import com.projectx.attendance.domain.Student;
import com.projectx.attendance.dto.AcademicDtos.AssessmentResponse;
import com.projectx.attendance.dto.AcademicDtos.AttendanceDay;
import com.projectx.attendance.dto.AcademicDtos.AttendanceHistory;
import com.projectx.attendance.dto.AcademicDtos.ChildSchoolRecord;
import com.projectx.attendance.dto.AcademicDtos.ParentCommentView;
import com.projectx.attendance.repo.AssessmentRepository;
import com.projectx.attendance.repo.ClassroomRepository;
import com.projectx.attendance.repo.StudentCommentRepository;
import com.projectx.attendance.repo.StudentRepository;
import com.projectx.common.exception.ForbiddenOperationException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.people.domain.Child;
import com.projectx.people.domain.ParentProfile;
import com.projectx.people.repo.ChildRepository;
import com.projectx.people.repo.ParentProfileRepository;
import com.projectx.people.service.GuardianAccessService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Per-student attendance history (staff) and the parent app's read-only view of a child's school record:
 * attendance, marks and the teacher comments that were explicitly shared with parents.
 */
@Service
@Transactional(readOnly = true)
public class StudentRecordService {

    static final int DEFAULT_DAYS = 30;
    static final int MAX_DAYS = 366;

    private final JdbcTemplate jdbc;
    private final StudentService studentService;
    private final TeacherScope teacherScope;
    private final StudentRepository studentRepository;
    private final ClassroomRepository classroomRepository;
    private final AssessmentRepository assessmentRepository;
    private final StudentCommentRepository commentRepository;
    private final ParentProfileRepository parentProfileRepository;
    private final ChildRepository childRepository;
    private final GuardianAccessService guardianAccessService;

    public StudentRecordService(JdbcTemplate jdbc, StudentService studentService, TeacherScope teacherScope,
                                StudentRepository studentRepository, ClassroomRepository classroomRepository,
                                AssessmentRepository assessmentRepository, StudentCommentRepository commentRepository,
                                ParentProfileRepository parentProfileRepository, ChildRepository childRepository,
                                GuardianAccessService guardianAccessService) {
        this.jdbc = jdbc;
        this.studentService = studentService;
        this.teacherScope = teacherScope;
        this.studentRepository = studentRepository;
        this.classroomRepository = classroomRepository;
        this.assessmentRepository = assessmentRepository;
        this.commentRepository = commentRepository;
        this.parentProfileRepository = parentProfileRepository;
        this.childRepository = childRepository;
        this.guardianAccessService = guardianAccessService;
    }

    /** Staff view - same access rule as the rest of a student's full details: admins or the class teacher. */
    public AttendanceHistory attendanceHistory(Long schoolId, Long studentId, LocalDate from, LocalDate to) {
        Student student = studentService.requireStudent(schoolId, studentId);
        teacherScope.requireClassTeacher(student);
        return history(student.getId(), from, to);
    }

    /** Parent view of one of their own children (any guardian, not just the primary one). */
    public ChildSchoolRecord childSchoolRecord(Long childId, LocalDate from, LocalDate to) {
        ParentProfile parent = parentProfileRepository.findByUserId(CurrentUserContext.get().userId())
                .orElseThrow(() -> new ForbiddenOperationException("No parent profile for current user"));
        Child child = childRepository.findById(childId).orElseThrow(() -> ResourceNotFoundException.of("Child", childId));
        if (!guardianAccessService.isGuardian(child, parent.getId())) {
            // 404, not 403: don't confirm that someone else's child id exists.
            throw ResourceNotFoundException.of("Child", childId);
        }

        Student student = studentRepository.findByChildId(childId).orElse(null);
        if (student == null) {
            return new ChildSchoolRecord(childId, false, null, null, null, null, List.of(), List.of());
        }
        Classroom classroom = student.getClassroomId() == null ? null
                : classroomRepository.findById(student.getClassroomId()).orElse(null);
        List<AssessmentResponse> assessments = assessmentRepository
                .findByStudentId(student.getId(), PageRequest.of(0, AcademicRecordService.MAX_HISTORY,
                        Sort.by(Sort.Order.desc("examDate"), Sort.Order.desc("id"))))
                .stream().map(AssessmentResponse::from).toList();
        List<ParentCommentView> comments = commentRepository
                .findByStudentIdAndSharedWithParentTrue(student.getId(), PageRequest.of(0, AcademicRecordService.MAX_HISTORY,
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))))
                .stream().map(ParentCommentView::from).toList();

        return new ChildSchoolRecord(childId, true, (student.getFirstName() + " " + student.getLastName()).trim(),
                classroom == null ? null : classroom.getName(), classroom == null ? null : classroom.getSection(),
                history(student.getId(), from, to), assessments, comments);
    }

    private AttendanceHistory history(Long studentId, LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : SchoolTime.today();
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1L);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("from must not be after to");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) {
            throw new IllegalArgumentException("Date range can be at most " + MAX_DAYS + " days");
        }
        // Uses idx_school_attendance_student_date; the date bounds also prune to the right month partitions.
        List<AttendanceDay> days = jdbc.query("""
                SELECT attendance_date, status FROM school_attendance
                WHERE student_id = ? AND attendance_date BETWEEN ? AND ?
                ORDER BY attendance_date DESC
                """, (rs, i) -> new AttendanceDay(rs.getObject(1, LocalDate.class), rs.getString(2)), studentId, start, end);

        int present = 0;
        int absent = 0;
        int late = 0;
        for (AttendanceDay day : days) {
            switch (day.status()) {
                case "PRESENT" -> present++;
                case "ABSENT" -> absent++;
                case "LATE" -> late++;
                default -> { }
            }
        }
        int marked = present + absent + late;
        Double percent = marked == 0 ? null : Math.round((present + late) * 1000.0 / marked) / 10.0;
        return new AttendanceHistory(start, end, present, absent, late, percent, days);
    }
}
