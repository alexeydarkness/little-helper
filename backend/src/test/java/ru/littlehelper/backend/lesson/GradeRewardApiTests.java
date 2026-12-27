package ru.littlehelper.backend.lesson;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.littlehelper.backend.auth.JwtService;
import ru.littlehelper.backend.connection.ConnectionService;
import ru.littlehelper.backend.user.Role;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class GradeRewardApiTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired ConnectionService connections;

    private User student;
    private User tutor;

    private User account(Role role) {
        String name = "reward" + UUID.randomUUID().toString().substring(0, 10);
        return users.saveAndFlush(new User(name, name + "@test.com", "unused", name, null, role));
    }

    @BeforeEach
    void setup() {
        student = account(Role.STUDENT);
        tutor = account(Role.TUTOR);
        connect(student);
    }

    private void connect(User learner) {
        Long requestId = connections.request(learner.getId(), tutor.getId()).id();
        connections.decide(tutor.getId(), requestId, true);
    }

    private ResultActions save(User actor, User recipient, Long id, Integer lesson, Integer homework) throws Exception {
        String body = """
                {"studentId":%d,"subject":"Алгебра","date":"2026-12-01",
                 "startTime":"09:00","endTime":"10:00","paid":false,"grades":{"lesson":%s,"homework":%s}}
                """.formatted(recipient.getId(), lesson, homework);
        MockHttpServletRequestBuilder request = id == null
                ? post("/api/v1/lessons") : put("/api/v1/lessons/" + id);
        return mvc.perform(request.header("Authorization", "Bearer " + jwt.createToken(actor))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long create(Integer lesson, Integer homework) throws Exception {
        String response = save(tutor, student, null, lesson, homework)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private void balance(User user, int expected) throws Exception {
        for (String endpoint : new String[]{"/api/v1/users/me", "/api/v1/shop"}) {
            mvc.perform(get(endpoint).header("Authorization", "Bearer " + jwt.createToken(user)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(expected));
        }
    }

    @Test
    void creditsBothGradesAtCreationAndRejectsDuplicateBooking() throws Exception {
        create(5, 5);
        save(tutor, student, null, 5, 5).andExpect(status().isConflict());
        balance(student, 100);
        balance(tutor, 0);
    }

    @Test
    void creditsOnlyImprovementsPerGradeIncludingAfterClearing() throws Exception {
        long id = create(null, null);
        save(tutor, student, id, 1, 2).andExpect(status().isOk());
        balance(student, 0);
        save(tutor, student, id, 3, null).andExpect(status().isOk());
        balance(student, 10);
        save(tutor, student, id, 4, 3).andExpect(status().isOk());
        balance(student, 40);
        save(tutor, student, id, 4, 3).andExpect(status().isOk());
        save(tutor, student, id, null, null).andExpect(status().isOk());
        balance(student, 40);
        save(tutor, student, id, 3, 5).andExpect(status().isOk());
        balance(student, 80);
        save(tutor, student, id, 5, 4).andExpect(status().isOk());
        balance(student, 100);
        mvc.perform(delete("/api/v1/lessons/" + id).header("Authorization", "Bearer " + jwt.createToken(tutor)))
                .andExpect(status().isNoContent());
        balance(student, 100);
    }

    @Test
    void cannotTransferARecordedLessonOrItsRewardsToAnotherConnectedStudent() throws Exception {
        long id = create(4, null);
        User other = account(Role.STUDENT);
        connect(other);
        save(tutor, other, id, 5, 5).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/lessons?date=2026-12-01").header("Authorization", "Bearer " + jwt.createToken(other)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        save(tutor, student, id, 4, null).andExpect(status().isOk());
        balance(other, 0);
        balance(student, 30);
    }

    @Test
    void invalidOrUnauthorizedEditsCannotMintCoins() throws Exception {
        long id = create(null, null);
        save(student, student, id, 5, 5).andExpect(status().isForbidden());
        save(account(Role.TUTOR), student, id, 5, 5).andExpect(status().isNotFound());
        save(tutor, student, id, 5, 6).andExpect(status().isBadRequest());
        balance(student, 0);
    }

    @Test
    void simultaneousRetriesCreditOnlyOnce() throws Exception {
        long id = create(null, null);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> update = () -> {
                start.await();
                return save(tutor, student, id, 5, 4).andReturn().getResponse().getStatus();
            };
            var first = pool.submit(update);
            var second = pool.submit(update);
            start.countDown();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(15, TimeUnit.SECONDS)).isEqualTo(200);
        }
        balance(student, 80);
    }
}
