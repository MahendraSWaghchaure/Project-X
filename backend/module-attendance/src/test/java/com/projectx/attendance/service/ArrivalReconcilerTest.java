package com.projectx.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.projectx.common.schedule.TransportHours;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class ArrivalReconcilerTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TransportHours transportHours = mock(TransportHours.class);
    private final ArrivalReconciler reconciler =
            new ArrivalReconciler(jdbc, mock(ArrivalService.class), transportHours, 48, 30, 200, 5);

    @Test
    void outsideTransportHoursTheScheduledRunLeavesTheDatabaseAlone() {
        when(transportHours.isActive()).thenReturn(false);
        reconciler.scheduledRun();
        verifyNoInteractions(jdbc);
    }

    @Test
    void duringTransportHoursTheScheduledRunQueriesTheDatabase() {
        when(transportHours.isActive()).thenReturn(true);
        reconciler.scheduledRun();
        assertThat(mockingDetails(jdbc).getInvocations()).isNotEmpty();
    }
}
