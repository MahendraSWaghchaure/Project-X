package com.projectx.tracking.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.projectx.common.schedule.TransportHours;
import com.projectx.school.repo.SchoolRepository;
import com.projectx.tracking.repo.TripRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class DelayMonitorJobTest {

    private final TripRepository tripRepository = mock(TripRepository.class);
    private final TransportHours transportHours = mock(TransportHours.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final DelayMonitorJob job = new DelayMonitorJob(tripRepository, mock(SchoolRepository.class),
            mock(GeofenceEvaluationService.class), transportHours, new TransactionTemplate(transactionManager));

    @Test
    void outsideTransportHoursItDoesNotEvenOpenATransaction() {
        when(transportHours.isActive()).thenReturn(false);
        job.scheduledRun();
        verifyNoInteractions(transactionManager, tripRepository);
    }

    @Test
    void duringTransportHoursItChecksTheActiveTrips() {
        when(transportHours.isActive()).thenReturn(true);
        when(tripRepository.findByStatusIn(any())).thenReturn(List.of());
        job.scheduledRun();
        verify(tripRepository).findByStatusIn(any());
    }
}
