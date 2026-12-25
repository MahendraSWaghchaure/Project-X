package com.projectx.tracking.service;

import com.projectx.common.exception.ForbiddenOperationException;
import com.projectx.common.exception.ResourceNotFoundException;
import com.projectx.common.security.CurrentUserContext;
import com.projectx.people.domain.Child;
import com.projectx.people.domain.ParentProfile;
import com.projectx.people.repo.ChildRepository;
import com.projectx.people.repo.ParentProfileRepository;
import com.projectx.people.service.GuardianAccessService;
import org.springframework.stereotype.Component;

/** Loads a child for the signed-in parent, refusing anyone who isn't one of that child's guardians. */
@Component
public class GuardedChildLookup {

    private final ChildRepository childRepository;
    private final ParentProfileRepository parentProfileRepository;
    private final GuardianAccessService guardianAccessService;

    public GuardedChildLookup(ChildRepository childRepository, ParentProfileRepository parentProfileRepository,
                              GuardianAccessService guardianAccessService) {
        this.childRepository = childRepository;
        this.parentProfileRepository = parentProfileRepository;
        this.guardianAccessService = guardianAccessService;
    }

    public Child requireMyChild(Long childId) {
        Long userId = CurrentUserContext.get().userId();
        ParentProfile parent = parentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ForbiddenOperationException("No parent profile for current user"));
        Child child = childRepository.findById(childId).orElseThrow(() -> ResourceNotFoundException.of("Child", childId));
        if (!guardianAccessService.isGuardian(child, parent.getId())) {
            throw new ForbiddenOperationException("Not a guardian of this child");
        }
        return child;
    }
}
