package ma.pfa.ambulance;

import java.util.concurrent.*;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.entity.*;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.*;
import ma.pfa.ambulance.service.*;
import ma.pfa.ambulance.simulation.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class MissionExecutionTest {
    @Autowired MissionExecutionService service;
    @Autowired InterventionRepository missions;
    @Autowired UtilisateurRepository users;
    @Autowired AccidentSimulationService accident;
    @Autowired FeuSceneService feu;
    @Autowired SimulationCoordinator coordinator;
    UtilisateurEntity user;
    InterventionEntity mission;
    TestingAuthenticationToken auth;

    @BeforeEach void prepare() {
        missions.deleteAll(); users.deleteAll();
        user = users.saveAndFlush(new UtilisateurEntity("Chauffeur", "driver@example.test", "hash", Role.CHAUFFEUR));
        mission = new InterventionEntity("AFFECTEE", false, 0, null, null);
        mission.setUtilisateur(user);
        mission.setDestinationCode(DestinationCatalogue.CODE);
        mission.setDestinationNom(DestinationCatalogue.NOM);
        mission = missions.saveAndFlush(mission);
        auth = new TestingAuthenticationToken(user.getEmail(), null, "ROLE_CHAUFFEUR");
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    private void status(int code, org.junit.jupiter.api.function.Executable action) {
        assertEquals(code, assertThrows(ResponseStatusException.class, action).getStatusCode().value());
    }
    @Test void sameMissionCompletesAndCannotBeStartedAgain() {
        var started = service.start(mission.getId(), auth);
        assertEquals("EN_COURS", missions.findById(mission.getId()).orElseThrow().getStatut());
        status(409, () -> service.start(mission.getId(), auth));
        service.finish(started, true, 301, new Point(33.58, -7.62));
        var saved = missions.findById(mission.getId()).orElseThrow();
        assertEquals(1, missions.count());
        assertEquals("ARRIVEE", saved.getStatut());
        assertNotNull(saved.getDateDebut()); assertNotNull(saved.getDateFin());
        assertEquals(33.58, saved.getLatitudeFinale());
        status(409, () -> service.start(mission.getId(), auth));
        assertTrue(service.assigned(auth).isEmpty());
    }
    @Test void requiresOwnerAssignmentActiveDriverAndSupportedDestination() {
        status(401, () -> service.start(mission.getId(), null));
        status(404, () -> service.start(999999L, auth));
        var other = users.saveAndFlush(new UtilisateurEntity("Autre", "other@example.test", "hash", Role.CHAUFFEUR));
        status(404, () -> service.start(mission.getId(), new TestingAuthenticationToken(other.getEmail(), null, "ROLE_CHAUFFEUR")));
        var admin = users.saveAndFlush(new UtilisateurEntity("Admin", "admin@example.test", "hash", Role.ADMIN));
        status(403, () -> service.start(mission.getId(), new TestingAuthenticationToken(admin.getEmail(), null, "ROLE_ADMIN")));
        mission.setDestinationCode(null); missions.saveAndFlush(mission);
        status(409, () -> service.start(mission.getId(), auth));
        assertFalse(service.assigned(auth).get(0).executable());
        mission.setDestinationCode(DestinationCatalogue.CODE); mission.setStatut("EN_ATTENTE"); missions.saveAndFlush(mission);
        status(409, () -> service.start(mission.getId(), auth));
        user.setActif(false); users.saveAndFlush(user);
        status(403, () -> service.start(mission.getId(), auth));
    }
    @Test void twoConcurrentRequestsCannotStartTheSameMission() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var go = new CountDownLatch(1);
            Callable<Integer> start = () -> {
                go.await();
                try { service.start(mission.getId(), auth); return 200; }
                catch (ResponseStatusException e) { return e.getStatusCode().value(); }
            };
            var a = pool.submit(start); var b = pool.submit(start); go.countDown();
            assertEquals(java.util.Set.of(200, 409), java.util.Set.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)));
        } finally { pool.shutdownNow(); }
    }
    @Test void bothScenariosRejectUnassignedMissionBeforeLaunchingSumo() {
        mission.setUtilisateur(null); mission.setStatut("EN_ATTENTE"); missions.saveAndFlush(mission);
        status(404, () -> accident.run(mission.getId(), true, false, 0));
        status(404, () -> feu.run(mission.getId(), true, 0, auth));
        assertEquals("EN_ATTENTE", missions.findById(mission.getId()).orElseThrow().getStatut());
        assertTrue(coordinator.acquire()); coordinator.release();
    }
    @Test void failedProcessIsRecordedAndStateRemainsPrivate() {
        var broken = new AccidentSimulationService(new SumoConfiguration("/missing-sumo-test", "missing-sumo"),
                new ReseauSumoService(), service, coordinator);
        status(502, () -> broken.run(mission.getId(), true, false, 0));
        var saved = missions.findById(mission.getId()).orElseThrow();
        assertEquals(1, missions.count()); assertEquals("ERREUR", saved.getStatut());
        assertNotNull(saved.getErreurSimulation()); assertNotNull(saved.getDateFin());
        assertEquals(mission.getId(), broken.state(auth).interventionId());
        assertNull(broken.state(new TestingAuthenticationToken("other@example.test", null, "ROLE_CHAUFFEUR")).interventionId());
        users.saveAndFlush(new UtilisateurEntity("Admin", "admin@example.test", "hash", Role.ADMIN));
        assertEquals(mission.getId(), broken.state(new TestingAuthenticationToken("admin@example.test", null, "ROLE_ADMIN")).interventionId());
        user.setEmail("renamed@example.test"); users.saveAndFlush(user);
        users.saveAndFlush(new UtilisateurEntity("Nouvel utilisateur", "driver@example.test", "hash", Role.CHAUFFEUR));
        assertNull(broken.state(auth).interventionId());
        assertEquals(mission.getId(), broken.state(new TestingAuthenticationToken("renamed@example.test", null, "ROLE_CHAUFFEUR")).interventionId());
    }
    @Test void sharedCoordinatorBlocksAllScenariosWithoutChangingMission() {
        assertTrue(coordinator.acquire());
        try {
            status(409, () -> accident.run(mission.getId(), true, false, 0));
            status(409, () -> feu.run(mission.getId(), true, 0, auth));
        } finally { coordinator.release(); }
        assertEquals("AFFECTEE", missions.findById(mission.getId()).orElseThrow().getStatut());
    }
}
