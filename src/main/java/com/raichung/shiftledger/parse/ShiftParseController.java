package com.raichung.shiftledger.parse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Shifts")
@RestController
@RequestMapping("/api/v1/shifts")
public class ShiftParseController {

    private final ShiftParseService parseService;

    public ShiftParseController(ShiftParseService parseService) {
        this.parseService = parseService;
    }

    @PostMapping("/parse")
    @Operation(summary = "Read a shift from plain text",
            description = "Turns a message like \"worked 5 to 11 at the cafe saturday\" into a draft shift. "
                    + "Nothing is saved. Post the draft to /api/v1/shifts once the user confirms it.")
    public ShiftDraft parse(@Valid @RequestBody ParseShiftRequest request) {
        return parseService.parse(request);
    }
}
