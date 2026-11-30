package com.company.maildigest.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImportantEmailDetectionServiceTest {

    private final ImportantEmailDetectionService service =
            new ImportantEmailDetectionService();

    @Test
    void detectsProductionIncidentsAsHighPriority() {
        ImportantEmailDetectionService.EmailAnalysis result =
                service.analyze("Production down", "Checkout is unavailable");

        assertEquals(
                ImportantEmailDetectionService.Importance.HIGH,
                result.importance());
        assertEquals("PRODUCTION_ALERT", result.category());
    }

    @Test
    void detectsMeetingAsMediumPriority() {
        ImportantEmailDetectionService.EmailAnalysis result =
                service.analyze("Meeting invitation", "Calendar invite for tomorrow");

        assertEquals(
                ImportantEmailDetectionService.Importance.MEDIUM,
                result.importance());
        assertEquals("MEETING", result.category());
    }

    @Test
    void defaultsOtherEmailToGeneralAndLow() {
        ImportantEmailDetectionService.EmailAnalysis result =
                service.analyze("Team newsletter", "Weekly update");

        assertEquals(
                ImportantEmailDetectionService.Importance.LOW,
                result.importance());
        assertEquals("GENERAL", result.category());
    }
}
