package ma.pfa.ambulance;

import ma.pfa.ambulance.entity.*;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.*;
import ma.pfa.ambulance.service.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MissionApiTest {
    @Autowired MockMvc mvc;
    @Autowired InterventionRepository missions;
    @Autowired UtilisateurRepository users;
    @Autowired MissionExecutionService execution;
    InterventionEntity mission;
    @BeforeEach void prepare() {
        missions.deleteAll(); users.deleteAll();
        users.saveAndFlush(new UtilisateurEntity("Admin", "admin@example.test", "hash", Role.ADMIN));
        var driver = users.saveAndFlush(new UtilisateurEntity("Driver", "driver@example.test", "hash", Role.CHAUFFEUR));
        users.saveAndFlush(new UtilisateurEntity("Other", "other@example.test", "hash", Role.CHAUFFEUR));
        mission = new InterventionEntity("AFFECTEE", false, 0, null, null);
        mission.setDestinationCode(DestinationCatalogue.CODE);
        mission.setDestinationNom(DestinationCatalogue.NOM);
        mission.setUtilisateur(driver);
        mission = missions.saveAndFlush(mission);
    }
    @Test void authenticationRolesCsrfAndRequiredIdAreEnforced() throws Exception {
        mvc.perform(get("/api/chauffeur/missions")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/simulation/accident/executer").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/simulation/accident/executer").with(user("admin@example.test").roles("ADMIN")).with(csrf())
                .param("interventionId", mission.getId().toString())).andExpect(status().isForbidden());
        mvc.perform(post("/api/simulation/accident/executer").with(user("driver@example.test").roles("CHAUFFEUR")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/simulation/accident/executer").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/simulation/feu/executer").with(user("other@example.test").roles("CHAUFFEUR")).with(csrf())
                .param("interventionId", mission.getId().toString())).andExpect(status().isNotFound());
        mvc.perform(post("/api/simulation/accident/executer").with(user("other@example.test").roles("CHAUFFEUR")).with(csrf())
                .param("interventionId", mission.getId().toString())).andExpect(status().isNotFound());
        mvc.perform(post("/api/simulation/accident/premiere-position").with(user("driver@example.test").roles("CHAUFFEUR")).with(csrf()))
                .andExpect(status().isForbidden());
    }
    @Test void listsOnlyAssignedMissionsAndAcceptsOnlyCatalogDestinations() throws Exception {
        mvc.perform(get("/api/chauffeur/missions").with(user("driver@example.test").roles("CHAUFFEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(mission.getId())).andExpect(jsonPath("$[0].executable").value(true));
        mvc.perform(get("/api/chauffeur/missions").with(user("other@example.test").roles("CHAUFFEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/admin/interventions").with(user("admin@example.test").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"destinationCode\":\"adresse-inventee\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/interventions").with(user("admin@example.test").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"destinationCode\":\"SOINS_DEMO\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.destination").value(DestinationCatalogue.NOM));
    }
    @Test void runningMissionCannotBeEditedDeletedOrReassigned() throws Exception {
        execution.start(mission.getId(), new TestingAuthenticationToken("driver@example.test", null, "ROLE_CHAUFFEUR"));
        String url = "/api/admin/interventions/" + mission.getId();
        mvc.perform(put(url).with(user("admin@example.test").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"destinationCode\":\"SOINS_DEMO\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete(url).with(user("admin@example.test").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(post(url + "/assign").with(user("admin@example.test").roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"chauffeurId\":null}"))
                .andExpect(status().isConflict());
    }
}
