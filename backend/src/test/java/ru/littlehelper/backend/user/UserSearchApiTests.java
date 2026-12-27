package ru.littlehelper.backend.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import ru.littlehelper.backend.auth.JwtService;

import java.util.UUID;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserSearchApiTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService tokens;

    @Test
    @Transactional
    void searchesOppositeRolesByNameAndReturnsOnlyPublicFields() throws Exception {
        String term = uniqueTerm();
        User tutor = account(term + "t", "Анна " + term, Role.TUTOR);
        User student = account(term + "s", "Саша " + term, Role.STUDENT);

        mvc.perform(search(tutor, "сАшА " + term))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        student.updateTutorSearchPreference(true);
        mvc.perform(search(tutor, "сАшА " + term))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(student.getId()))
                .andExpect(jsonPath("$[0].fullName").value(student.getFullName()))
                .andExpect(jsonPath("$[0].username").value(student.getUsername()))
                .andExpect(jsonPath("$[0].role").value("STUDENT"))
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].phone").doesNotExist())
                .andExpect(jsonPath("$[0].balance").doesNotExist())
                .andExpect(jsonPath("$[0].avatarBase64").doesNotExist());
        mvc.perform(search(student, term))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(tutor.getId()))
                .andExpect(jsonPath("$[0].role").value("TUTOR"));
    }

    @Test
    @Transactional
    void trimsNicknameSearchAndTreatsSqlPatternCharactersLiterally() throws Exception {
        String term = uniqueTerm();
        User tutor = account(term + "t", "Репетитор", Role.TUTOR);
        User student = account(term + "_user", "Саша " + term, Role.STUDENT);
        student.updateTutorSearchPreference(true);
        account(term + "xuser", "Петя " + term, Role.STUDENT).updateTutorSearchPreference(true);

        mvc.perform(search(tutor, "  @ " + term.toUpperCase(java.util.Locale.ROOT) + "_US  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(student.getId()));
        mvc.perform(search(tutor, term + "%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void validatesQueryAndRequiresAuthentication() throws Exception {
        String term = uniqueTerm();
        User tutor = account(term + "t", "Репетитор", Role.TUTOR);
        mvc.perform(get("/api/v1/users/search").param("q", term)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/search").header("Authorization", "Bearer " + tokens.createToken(tutor)))
                .andExpect(status().isBadRequest());
        mvc.perform(search(tutor, " @ x ")).andExpect(status().isBadRequest());
        mvc.perform(search(tutor, "a".repeat(101))).andExpect(status().isBadRequest());
    }

    @Test
    @Transactional
    void listsOptedInStudentsForTutorsAndKeepsThePreferenceAcrossLegacyProfileEdits() throws Exception {
        String term = uniqueTerm();
        User tutor = account(term + "t", "Tutor", Role.TUTOR);
        User student = account(term + "solo", "Student", Role.STUDENT);
        account(term + "other", "Other student", Role.STUDENT);

        mvc.perform(get("/api/v1/users/students")).andExpect(status().isUnauthorized());
        mvc.perform(directory(student, 0)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users/directory")
                        .header("Authorization", "Bearer " + tokens.createToken(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isNotEmpty())
                .andExpect(jsonPath("$.items[*].role", everyItem(is("TUTOR"))));

        mvc.perform(directory(tutor, -1)).andExpect(status().isBadRequest());
        mvc.perform(directory(tutor, 0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        String profile = "{\"username\":\"%s\",\"email\":\"%s\",\"fullName\":\"Student\""
                .formatted(student.getUsername(), student.getEmail());
        String bearer = "Bearer " + tokens.createToken(student);
        mvc.perform(put("/api/v1/users/me").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(profile + ",\"lookingForTutor\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lookingForTutor").value(true));
        mvc.perform(put("/api/v1/users/me").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(profile + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lookingForTutor").value(true));

        mvc.perform(search(tutor, "@" + student.getUsername()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(student.getId()));
        mvc.perform(directory(tutor, 0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(student.getId()))
                .andExpect(jsonPath("$.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.items[0].phone").doesNotExist())
                .andExpect(jsonPath("$.hasNext").value(false));

        for (int index = 1; index <= 20; index++) {
            User listed = account(term + "s" + index, "Student " + index, Role.STUDENT);
            listed.updateTutorSearchPreference(true);
        }
        mvc.perform(directory(tutor, 0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(20)).andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(directory(tutor, 1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.hasNext").value(false));

        mvc.perform(put("/api/v1/users/me").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(profile + ",\"lookingForTutor\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lookingForTutor").value(false));
        mvc.perform(directory(tutor, 0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(20)).andExpect(jsonPath("$.hasNext").value(false));
        mvc.perform(search(tutor, "@" + student.getUsername()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    private MockHttpServletRequestBuilder directory(User user, int page) {
        return get("/api/v1/users/students").param("page", String.valueOf(page))
                .header("Authorization", "Bearer " + tokens.createToken(user));
    }

    private MockHttpServletRequestBuilder search(User user, String term) {
        return get("/api/v1/users/search").param("q", term)
                .header("Authorization", "Bearer " + tokens.createToken(user));
    }

    private User account(String username, String fullName, Role role) {
        return users.saveAndFlush(new User(username, username + "@test.com", "unused", fullName, null, role));
    }

    private String uniqueTerm() {
        return "search" + UUID.randomUUID().toString().substring(0, 8);
    }
}
