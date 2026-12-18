package com.projectx.people.dto;

import com.projectx.common.geo.GeoPoint;
import com.projectx.common.geo.GeoPoints;
import com.projectx.identity.domain.UserAccount;
import com.projectx.identity.domain.UserStatus;
import com.projectx.people.domain.ParentProfile;
import java.time.Instant;

public record ParentResponse(
        Long id, Long invitedBySchoolId, String email, UserStatus accountStatus, String firstName, String lastName,
        String phone, String address, GeoPoint homeLocation, boolean hasPhoto, Instant photoUpdatedAt) {

    public static ParentResponse from(ParentProfile parent, UserAccount account) {
        GeoPoint home = parent.getHomeLocation() != null ? GeoPoints.toGeoPoint(parent.getHomeLocation()) : null;
        return new ParentResponse(parent.getId(), parent.getInvitedBySchoolId(), account.getEmail(), account.getStatus(),
                parent.getFirstName(), parent.getLastName(), parent.getPhone(), parent.getAddress(), home,
                parent.getPhotoData() != null, parent.getPhotoUpdatedAt());
    }
}
