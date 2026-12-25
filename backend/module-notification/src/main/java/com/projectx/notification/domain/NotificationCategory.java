package com.projectx.notification.domain;

import java.util.List;

/** What a notification is about, for filtering the feed. Derived from the template key's prefix ("trip.BOARDED" -> BUS). */
public enum NotificationCategory {
    BUS("trip.", "geofence.", "sos."),
    ATTENDANCE("arrival."),
    PAYMENTS("payment.");

    private final List<String> templatePrefixes;

    NotificationCategory(String... templatePrefixes) {
        this.templatePrefixes = List.of(templatePrefixes);
    }

    public List<String> templatePrefixes() {
        return templatePrefixes;
    }
}
