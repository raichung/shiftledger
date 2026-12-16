package com.raichung.shiftledger.parse;

import java.time.OffsetDateTime;
import java.util.List;

// a shift the user still has to check. nothing is saved yet.
// the fields match the normal create shift request, so the frontend can post it straight to /api/v1/shifts
public record ShiftDraft(Long jobId, String employerName,
                         OffsetDateTime startTime, OffsetDateTime endTime,
                         int breakMinutes, String note, List<String> problems) {}
