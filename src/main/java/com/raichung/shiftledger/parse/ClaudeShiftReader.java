package com.raichung.shiftledger.parse;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.util.List;

@Component
class ClaudeShiftReader implements ShiftReader {

    // the rules the model follows every time
    private static final String RULES = """
            You turn a casual worker's message about one shift into structured data.

            Rules:
            - employerName must be copied exactly from the user's job list. Short forms are fine to match,
              like "woolies" for Woolworths or "the cafe" when only one job is a cafe. If you can't tell which job, use "".
            - date is yyyy-MM-dd. Work out words like "today", "yesterday" or "saturday" from today's date.
              Use the tense: "worked saturday" means the most recent saturday, "working saturday" means the next one.
            - startTime and endTime are 24 hour HH:mm. Use common sense for am and pm, so "5 to 11" at a cafe at night is 17:00 to 23:00.
            - breakMinutes is 0 if no break is mentioned.
            - note is anything extra worth keeping, otherwise "".
            - problem: if something important is missing or unclear, fill what you can and explain it in one short sentence.
              Otherwise problem is "".
            - If you don't know a value, use "". Never invent a job, a date or a time.
            """;

    private final ChatClient chat;

    ClaudeShiftReader(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(RULES).build();
    }

    @Override
    public AiShift read(String text, List<String> employerNames, LocalDate today) {
        String message = """
                Today is %s (%s).
                My jobs: %s
                Message: %s
                """.formatted(today, today.getDayOfWeek(), String.join(", ", employerNames), text);

        // validateSchema checks the json and asks the model to fix it if it's wrong
        return chat.prompt()
                .user(message)
                .call()
                .entity(AiShift.class, spec -> spec.validateSchema());
    }
}
