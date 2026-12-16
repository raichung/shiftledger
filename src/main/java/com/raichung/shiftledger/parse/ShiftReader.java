package com.raichung.shiftledger.parse;

import java.time.LocalDate;
import java.util.List;

// turns a plain sentence into shift details. the real one calls claude, tests use a fake
public interface ShiftReader {

    AiShift read(String text, List<String> employerNames, LocalDate today);
}
