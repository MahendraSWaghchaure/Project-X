package com.projectx.school.web;

import com.projectx.common.web.ApiResponse;
import com.projectx.school.dto.SchoolDirectoryEntry;
import com.projectx.school.service.SchoolService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Unauthenticated and rate limited (RateLimitFilter): lets a parent pick their school while registering. */
@RestController
public class PublicSchoolController {

    private final SchoolService schoolService;

    public PublicSchoolController(SchoolService schoolService) {
        this.schoolService = schoolService;
    }

    /** At most ten matches; fewer than three characters returns nothing, so the list of schools cannot simply be read out. */
    @GetMapping("/public/schools")
    public ApiResponse<List<SchoolDirectoryEntry>> search(@RequestParam String q) {
        return ApiResponse.ok(schoolService.searchDirectory(q));
    }
}
