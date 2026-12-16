package com.raichung.shiftledger.parse;

// what the ai pulls out of the message. plain strings so we can check every field ourselves.
// empty string means "not sure", never null, so the json schema stays simple
public record AiShift(
        String employerName, // copied from the user's job list, or "" if unclear
        String date,         // yyyy-MM-dd
        String startTime,    // HH:mm, 24 hour
        String endTime,      // HH:mm, 24 hour
        int breakMinutes,
        String note,
        String problem       // anything missing or unclear, "" if all good
) {}
