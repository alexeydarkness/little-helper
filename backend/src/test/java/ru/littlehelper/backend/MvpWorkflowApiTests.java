package ru.littlehelper.backend;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.littlehelper.backend.auth.JwtService;
import ru.littlehelper.backend.user.Role;
import ru.littlehelper.backend.user.User;
import ru.littlehelper.backend.user.UserRepository;

import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MvpWorkflowApiTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService tokens;

    @Test
    void tutorPublishesSearchableQuestionnaireAndOldClientCanEditProfile() throws Exception {
        User tutor = account(Role.TUTOR);
        User student = account(Role.STUDENT);
        String subjects = "Алгебра " + UUID.randomUUID();
        String questionnaire = """
                ,"questionnaire":{"subjects":"%s","experienceYears":4,"lessonPrice":1500}
                """.formatted(subjects);

        profile(student, questionnaire).andExpect(status().isForbidden());
        profile(tutor, ",\"questionnaire\":{\"subjects\":\"Алгебра\"}").andExpect(status().isBadRequest());
        profile(tutor, questionnaire).andExpect(status().isOk()).andExpect(jsonPath("$.questionnaire.subjects").value(subjects));
        profile(tutor, "").andExpect(status().isOk()).andExpect(jsonPath("$.questionnaire.lessonPrice").value(1500));
        mvc.perform(auth(get("/api/v1/users/search").param("q", subjects), student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].questionnaire.experienceYears").value(4))
                .andExpect(jsonPath("$[0].email").doesNotExist());
        profile(tutor, ",\"questionnaire\":{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.questionnaire").doesNotExist());
    }

    @Test
    void onlyRecipientCanDecideAndAcceptedStudentAppearsInTutorRoster() throws Exception {
        User tutor = account(Role.TUTOR);
        User student = account(Role.STUDENT);
        User outsider = account(Role.TUTOR);

        request(tutor, outsider).andExpect(status().isBadRequest());
        request(tutor, student).andExpect(status().isNotFound());
        long id = ((Number) JsonPath.read(request(student, tutor).andExpect(status().isOk())
                .andExpect(jsonPath("$.incoming").value(false)).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        request(student, tutor).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(auth(get("/api/v1/connections"), tutor)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].incoming").value(true));
        decide(student, id, true).andExpect(status().isForbidden());
        decide(outsider, id, true).andExpect(status().isNotFound());
        decide(tutor, id, false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        request(tutor, student).andExpect(status().isNotFound());
        profile(student, ",\"lookingForTutor\":true").andExpect(status().isOk());
        request(tutor, student).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        decide(student, id, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        profile(student, ",\"lookingForTutor\":false").andExpect(status().isOk());
        request(tutor, student).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        mvc.perform(auth(get("/api/v1/connections"), outsider)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(auth(get("/api/v1/lessons/students"), tutor)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(student.getId())).andExpect(jsonPath("$[0].connected").value(true));
    }

    @Test
    void gradesReachStudentAndSurviveLessonEditsFromOldClients() throws Exception {
        User tutor = account(Role.TUTOR);
        User student = account(Role.STUDENT);
        String response = request(student, tutor).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        decide(tutor, ((Number) JsonPath.read(response, "$.id")).longValue(), true).andExpect(status().isOk());
        String lesson = """
                {"studentId":%d,"subject":"Алгебра","date":"2026-12-05","startTime":"12:00","endTime":"13:00","paid":false%s}
                """;
        mvc.perform(auth(post("/api/v1/lessons"), tutor).contentType(APPLICATION_JSON)
                        .content(lesson.formatted(student.getId(), ",\"grades\":{\"lesson\":6}")))
                .andExpect(status().isBadRequest());
        long id = ((Number) JsonPath.read(mvc.perform(auth(post("/api/v1/lessons"), tutor).contentType(APPLICATION_JSON)
                        .content(lesson.formatted(student.getId(), ",\"grades\":{\"lesson\":4,\"homework\":5}")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        mvc.perform(auth(put("/api/v1/lessons/" + id), tutor).contentType(APPLICATION_JSON)
                .content(lesson.formatted(student.getId(), ""))).andExpect(status().isOk());
        mvc.perform(auth(get("/api/v1/lessons?date=2026-12-05"), student)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].grades.lesson").value(4)).andExpect(jsonPath("$[0].grades.homework").value(5));
        mvc.perform(auth(put("/api/v1/lessons/" + id), tutor).contentType(APPLICATION_JSON)
                        .content(lesson.formatted(student.getId(), ",\"grades\":{\"lesson\":null,\"homework\":5}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grades.lesson").doesNotExist())
                .andExpect(jsonPath("$.grades.homework").value(5));
    }

    private ResultActions profile(User user, String extras) throws Exception {
        return mvc.perform(auth(put("/api/v1/users/me"), user).contentType(APPLICATION_JSON).content("""
                {"username":"%s","email":"%s","fullName":"Обновлённое имя"%s}
                """.formatted(user.getUsername(), user.getEmail(), extras)));
    }

    private ResultActions request(User from, User to) throws Exception {
        return mvc.perform(auth(post("/api/v1/connections"), from).contentType(APPLICATION_JSON)
                .content("{\"userId\":" + to.getId() + "}"));
    }

    private ResultActions decide(User recipient, long id, boolean accept) throws Exception {
        return mvc.perform(auth(put("/api/v1/connections/" + id + "/decision"), recipient).contentType(APPLICATION_JSON)
                .content("{\"accept\":" + accept + "}"));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, User user) {
        return request.header("Authorization", "Bearer " + tokens.createToken(user));
    }

    private User account(Role role) {
        String handle = "mvp" + UUID.randomUUID().toString().substring(0, 8);
        return users.saveAndFlush(new User(handle, handle + "@example.test", "unused", handle, null, role));
    }
}
