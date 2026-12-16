package com.raichung.shiftledger.parse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// short limit keeps the ai cost tiny
public record ParseShiftRequest(@NotBlank @Size(max = 300) String text) {}
