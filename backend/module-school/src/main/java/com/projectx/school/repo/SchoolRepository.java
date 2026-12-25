package com.projectx.school.repo;

import com.projectx.school.domain.School;
import com.projectx.school.domain.SchoolStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SchoolRepository extends JpaRepository<School, Long>, JpaSpecificationExecutor<School> {
    long countByStatus(SchoolStatus status);

    /** Name or city contains the text; Spring Data escapes LIKE wildcards in it. */
    List<School> findTop10ByStatusAndNameContainingIgnoreCaseOrStatusAndCityContainingIgnoreCaseOrderByNameAsc(
            SchoolStatus nameStatus, String name, SchoolStatus cityStatus, String city);

    /** Backs the platform-admin location filter - the frontend resolves a Country/State/Region selection down to a set of district ids (via /geo/districts) before calling this, so module-school never needs to depend on module-geo itself. */
    List<School> findByDistrictIdIn(Collection<Long> districtIds);
}
