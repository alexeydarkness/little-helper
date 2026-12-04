package ru.littlehelper.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"spring.mail.host=", "app.email-verification.from="})
@AutoConfigureMockMvc
class BackendApplicationTests {

	@Autowired MockMvc mvc;

	@Test
	void contextLoads() {
	}

	@Test
	void servesSwaggerInDevAndDocumentsJwtForProtectedRoutes() throws Exception {
		mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
		mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
		mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk())
				.andExpect(jsonPath("$.url").value("/v3/api-docs"));
		mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
		mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
				.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").doesNotExist())
				.andExpect(jsonPath("$.paths['/api/v1/lessons'].get.security[0].bearerAuth").isArray())
				.andExpect(jsonPath("$.paths['/api/v1/lessons'].get.parameters.length()").value(1))
				.andExpect(jsonPath("$.paths['/api/v1/lessons'].get.parameters[0].name").value("date"))
				.andExpect(jsonPath("$.paths['/api/v1/lessons'].get.responses['200'].content['application/json']").exists())
				.andExpect(jsonPath("$.paths['/api/v1/shop/appearance'].put").exists());
		mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
	}

	@Test
	void passwordResetReportsUnavailableMailForAnyAddress() throws Exception {
		for (String email : new String[]{"tutor@demo.test", "missing-account@example.com"}) {
			mvc.perform(post("/api/v1/auth/request-password-reset")
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"email\":\"%s\"}".formatted(email)))
					.andExpect(status().isServiceUnavailable());
		}
	}

}
