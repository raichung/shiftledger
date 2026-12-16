package com.raichung.shiftledger;

import com.jayway.jsonpath.JsonPath;
import com.raichung.shiftledger.parse.AiShift;
import com.raichung.shiftledger.parse.ShiftReader;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import java.util.UUID;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiIntegrationTest {

    @Autowired
    MockMvc mvc;

    // fake ai so tests never call claude or need a key
    @MockitoBean
    ShiftReader shiftReader;

    @Test
    void noTokenNoAccess() throws Exception {
        mvc.perform(get("/api/v1/jobs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void signUpThenLogIn() throws Exception {
        String email = randomEmail();
        String token = signUpAndLogIn(email);

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        String email = randomEmail();
        signUpAndLogIn(email);

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"not-my-password"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void saturdayShiftGetsSaturdayRate() throws Exception {
        String token = signUpAndLogIn(randomEmail());
        long jobId = createJob(token);

        // 5pm to 10:30pm with a 30 min break = 5h at 36.60
        postShift(token, jobId, "2026-11-07T17:00:00+10:30", "2026-11-07T22:30:00+10:30", 30)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shift.pay").value(183.00))
                .andExpect(jsonPath("$.warnings").isEmpty());
    }

    @Test
    void christmasDayGetsHolidayRate() throws Exception {
        // holiday dates come from the V3 migration, so this hits the real table
        String token = signUpAndLogIn(randomEmail());
        long jobId = createJob(token);

        postShift(token, jobId, "2026-12-25T10:00:00+10:30", "2026-12-25T16:00:00+10:30", 0)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shift.pay").value(366.00));
    }

    @Test
    void overlappingShiftIsBlocked() throws Exception {
        String token = signUpAndLogIn(randomEmail());
        long jobId = createJob(token);

        postShift(token, jobId, "2026-11-07T17:00:00+10:30", "2026-11-07T22:30:00+10:30", 0)
                .andExpect(status().isCreated());

        postShift(token, jobId, "2026-11-07T20:00:00+10:30", "2026-11-07T23:00:00+10:30", 0)
                .andExpect(status().isConflict());
    }

    @Test
    void cantTouchSomeoneElsesJob() throws Exception {
        String alice = signUpAndLogIn(randomEmail());
        long alicesJob = createJob(alice);
        String bob = signUpAndLogIn(randomEmail());

        mvc.perform(get("/api/v1/jobs").header("Authorization", "Bearer " + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        postShift(bob, alicesJob, "2026-11-10T09:00:00+10:30", "2026-11-10T17:00:00+10:30", 0)
                .andExpect(status().isNotFound());
    }

    @Test
    void visaHoursAddUpPerFortnight() throws Exception {
        String token = signUpAndLogIn(randomEmail());
        long jobId = createJob(token);

        // tue 24 nov, 8 hours, only inside the fortnight starting mon 23 nov
        postShift(token, jobId, "2026-11-24T09:00:00+10:30", "2026-11-24T17:00:00+10:30", 0)
                .andExpect(status().isCreated());
        // tue 1 dec, 7.5 hours after the break, inside both fortnights
        postShift(token, jobId, "2026-12-01T09:00:00+10:30", "2026-12-01T17:00:00+10:30", 30)
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/shifts/fortnights?date=2026-12-02").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].start").value("2026-11-23"))
                .andExpect(jsonPath("$[0].hoursWorked").value(15.5))
                .andExpect(jsonPath("$[1].start").value("2026-11-30"))
                .andExpect(jsonPath("$[1].end").value("2026-12-13"))
                .andExpect(jsonPath("$[1].hoursWorked").value(7.5))
                .andExpect(jsonPath("$[1].hoursLeft").value(40.5))
                .andExpect(jsonPath("$[1].overLimit").value(false));
    }

    @Test
    void parseReturnsADraftAndSavesNothing() throws Exception {
        String token = signUpAndLogIn(randomEmail());
        long jobId = createJob(token);
        given(shiftReader.read(anyString(), anyList(), any()))
                .willReturn(new AiShift("Test Cafe", "2026-11-07", "17:00", "23:00", 30, "", ""));

        mvc.perform(post("/api/v1/shifts/parse")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":"worked 5 to 11 at the cafe saturday, 30 min break"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(jobId))
                .andExpect(jsonPath("$.employerName").value("Test Cafe"))
                .andExpect(jsonPath("$.startTime").value(startsWith("2026-11-07T17:00")))
                .andExpect(jsonPath("$.breakMinutes").value(30))
                .andExpect(jsonPath("$.problems").isEmpty());

        // it's only a draft, so no shift exists yet
        mvc.perform(get("/api/v1/shifts").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void parseNeedsText() throws Exception {
        String token = signUpAndLogIn(randomEmail());

        mvc.perform(post("/api/v1/shifts/parse")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"text":""}
                                """))
                .andExpect(status().isBadRequest());
    }

    // helpers

    private String signUpAndLogIn(String email) throws Exception {
        mvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"test-password-1","displayName":"Test"}
                                """.formatted(email)))
                .andExpect(status().isCreated());

        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"test-password-1"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(body, "$.accessToken");
    }

    private long createJob(String token) throws Exception {
        String body = mvc.perform(post("/api/v1/jobs")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employerName":"Test Cafe","weekdayRate":30.50,"saturdayRate":36.60,
                                 "sundayRate":42.70,"publicHolidayRate":61.00}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Number id = JsonPath.read(body, "$.id");
        return id.longValue();
    }

    private ResultActions postShift(String token, long jobId, String start, String end, int breakMinutes)
            throws Exception {
        return mvc.perform(post("/api/v1/shifts")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"jobId":%d,"startTime":"%s","endTime":"%s","breakMinutes":%d}
                        """.formatted(jobId, start, end, breakMinutes)));
    }

    // new user per test so tests don't depend on each other
    private static String randomEmail() {
        return "test-" + UUID.randomUUID() + "@example.com";
    }

    @Test
    void apiDocsArePublic() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }
}
