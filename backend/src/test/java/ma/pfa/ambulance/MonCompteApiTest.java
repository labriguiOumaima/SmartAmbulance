package ma.pfa.ambulance;

import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MonCompteApiTest {
    @Autowired MockMvc mvc;
    @Autowired UtilisateurRepository users;
    @Autowired InterventionRepository missions;
    @Autowired PasswordEncoder encoder;

    @BeforeEach void prepare() {
        missions.deleteAll(); users.deleteAll();
        users.saveAndFlush(new UtilisateurEntity("Driver", "driver@example.test", encoder.encode("Original123!"), Role.CHAUFFEUR));
        users.saveAndFlush(new UtilisateurEntity("Other", "other@example.test", encoder.encode("Original123!"), Role.CHAUFFEUR));
    }

    @Test void authenticationAndCsrfAreRequired() throws Exception {
        mvc.perform(patch("/api/auth/me").with(csrf()).contentType("application/json")
                .content("{\"nom\":\"Name\",\"email\":\"driver@example.test\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/auth/me").with(user("driver@example.test").roles("CHAUFFEUR"))
                .contentType("application/json").content("{\"nom\":\"Name\",\"email\":\"driver@example.test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test void onlyOwnProfileChangesAndRoleCannotBeInjected() throws Exception {
        mvc.perform(patch("/api/auth/me").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf())
                .contentType("application/json").content("{\"nom\":\"Renamed\",\"email\":\"driver@example.test\",\"role\":\"ADMIN\",\"id\":999}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.compte.nom").value("Renamed"))
                .andExpect(jsonPath("$.compte.role").value("CHAUFFEUR"))
                .andExpect(jsonPath("$.reconnexionRequise").value(false));
        assertEquals("Other", users.findByEmail("other@example.test").orElseThrow().getNom());
    }

    @Test void incorrectCurrentPasswordAndDuplicateEmailLeaveProfileUnchanged() throws Exception {
        mvc.perform(patch("/api/auth/me").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf())
                .contentType("application/json").content("{\"nom\":\"Renamed\",\"email\":\"new@example.test\",\"currentPassword\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/auth/me").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf())
                .contentType("application/json").content("{\"nom\":\"Renamed\",\"email\":\"other@example.test\",\"currentPassword\":\"Original123!\"}"))
                .andExpect(status().isConflict());
        assertEquals("Driver", users.findByEmail("driver@example.test").orElseThrow().getNom());
    }

    @Test void sensitiveChangePersistsHashAndEndsCurrentSession() throws Exception {
        var session = new MockHttpSession();
        mvc.perform(patch("/api/auth/me").session(session).with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf())
                .contentType("application/json").content("{\"nom\":\"Driver\",\"email\":\"NEW@example.test\",\"currentPassword\":\"Original123!\",\"newPassword\":\"Changed123!\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.compte.email").value("new@example.test"))
                .andExpect(jsonPath("$.reconnexionRequise").value(true))
                .andExpect(jsonPath("$.compte.motDePasseHash").doesNotExist());
        assertTrue(session.isInvalid());
        var account = users.findByEmail("new@example.test").orElseThrow();
        assertTrue(encoder.matches("Changed123!", account.getMotDePasseHash()));
        assertFalse(encoder.matches("Original123!", account.getMotDePasseHash()));
        assertTrue(users.findByEmail("driver@example.test").isEmpty());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "new@example.test").param("password", "Changed123!"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).param("email", "new@example.test").param("password", "Original123!"))
                .andExpect(status().isUnauthorized());
    }

    @Test void shortPasswordIsRejectedWithoutSaving() throws Exception {
        mvc.perform(patch("/api/auth/me").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf())
                .contentType("application/json").content("{\"nom\":\"Driver\",\"email\":\"driver@example.test\",\"currentPassword\":\"Original123!\",\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest());
        assertTrue(encoder.matches("Original123!", users.findByEmail("driver@example.test").orElseThrow().getMotDePasseHash()));
    }
}
