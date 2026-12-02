package com.raichung.shiftledger.shift;

import java.time.LocalDate;

// hours in one visa fortnight, monday to the sunday 13 days later
public record FortnightHours(LocalDate start, LocalDate end, double hoursWorked,
                             double hoursLeft, int limitHours, boolean overLimit) {}
