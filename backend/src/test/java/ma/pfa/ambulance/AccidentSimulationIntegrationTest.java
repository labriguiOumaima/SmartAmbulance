package ma.pfa.ambulance;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import ma.pfa.ambulance.service.DestinationCatalogue;

import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import ma.pfa.ambulance.service.ReseauSumoService;
import ma.pfa.ambulance.simulation.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;


import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "SUMO_BINARY",
        matches = ".+"
)
@SpringBootTest
@ActiveProfiles("test")
class AccidentSimulationIntegrationTest {
    @Autowired AccidentSimulationService service;
    @Autowired FeuSceneService feu;
    @Autowired InterventionRepository interventions;
    @Autowired UtilisateurRepository utilisateurs;

    private InterventionEntity mission(UtilisateurEntity user) {
        var mission = new InterventionEntity("AFFECTEE", false, 0, null, null);
        mission.setUtilisateur(user);
        mission.setDestinationNom(DestinationCatalogue.NOM);
        mission.setDestinationCode(DestinationCatalogue.CODE);
        return interventions.saveAndFlush(mission);
    }

    @AfterEach
    void nettoyerAuthentification() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void detourEtEnregistrementAvecUtilisateurConnecte() {
        String email = "chauffeur-test@example.test";

        var utilisateur = new UtilisateurEntity(
                "Chauffeur Test",
                email,
                "hash-utilise-uniquement-par-le-test",
                Role.CHAUFFEUR
        );

        var context = SecurityContextHolder.createEmptyContext();

        context.setAuthentication(
                new TestingAuthenticationToken(
                        email,
                        null,
                        "ROLE_CHAUFFEUR"
                )
        );

        SecurityContextHolder.setContext(context);

        interventions.deleteAll();
        utilisateurs.deleteAll();
        utilisateur = utilisateurs.saveAndFlush(utilisateur);
        var first = mission(utilisateur);
        var second = mission(utilisateur);
        var reference = service.run(first.getId(), false, false, 0);
        var controlled = service.run(second.getId(), true, false, 0);
        assertEquals(first.getId(), reference.etat().interventionId());
        assertEquals(second.getId(), controlled.etat().interventionId());
        assertEquals(2, interventions.count(), "La simulation ne doit pas créer de doublon.");

        assertEquals("ARRIVEE", reference.etat().statut());
        assertEquals("ARRIVEE", controlled.etat().statut());

        assertTrue(
                reference.tronconsParcourus()
                        .contains(AccidentSimulationService.BLOCKED)
        );

        assertFalse(
                controlled.tronconsParcourus()
                        .contains(AccidentSimulationService.BLOCKED)
        );

        assertFalse(
                controlled.etat().troncons()
                        .contains(AccidentSimulationService.BLOCKED)
        );

        assertTrue(controlled.etat().detourApplique());

        assertNotEquals(
                controlled.etat().routeInitiale(),
                controlled.etat().troncons()
        );

        assertEquals(
                AccidentSimulationService.DESTINATION,
                controlled.etat().troncon()
        );

        assertNotNull(controlled.etat().arriveeSoins());
        assertNotNull(controlled.etat().fin());

        assertTrue(
                controlled.etat().fin()
                        >= controlled.etat().arriveeSoins() + 20
        );

        assertFalse(controlled.etat().route().isEmpty());

        assertTrue(
                controlled.trace().stream().allMatch(
                        sample ->
                                sample.position().lat() > 33
                                && sample.position().lat() < 34
                                && sample.position().lng() > -8
                                && sample.position().lng() < -7
                )
        );

        var saved = interventions.findById(second.getId()).orElseThrow();
        assertEquals(utilisateur.getId(), saved.getUtilisateur().getId());
        assertEquals("ARRIVEE", saved.getStatut());
        assertNotNull(saved.getDateDebut());
        assertNotNull(saved.getDateFin());
        assertEquals(controlled.etat().tempsSimulation(), saved.getTempsSimulation());
    }
    @ParameterizedTest
    @ValueSource(ints = {7, 42, 123, 2026, 1000})
    void incidentAleatoireDetecteEtContourneSansDoublon(int seed) {
        interventions.deleteAll(); utilisateurs.deleteAll();
        var user = utilisateurs.saveAndFlush(new UtilisateurEntity(
                "Feu Test", "feu@example.test", "hash", Role.CHAUFFEUR));
        var mission = mission(user);
        var auth = new TestingAuthenticationToken(user.getEmail(), null, "ROLE_CHAUFFEUR");
        var result = feu.run(mission.getId(), true, 0, auth, seed);
        assertEquals("ARRIVEE", result.statut());
        assertEquals(seed, result.graine());
        assertTrue(result.detourApplique(), "Un détour doit suivre la détection dans cet essai.");
        assertEquals(1, result.blocages().size());
        assertTrue(result.blocages().get(0).detecteA() >= result.depart() + 8);
        assertNotEquals(result.routeInitiale(), result.route());
        assertTrue(interventions.findById(mission.getId()).orElseThrow().isDetourApplique());
        assertEquals(mission.getId(), result.interventionId());
        assertEquals(1, interventions.count());
        assertEquals("ARRIVEE", interventions.findById(mission.getId()).orElseThrow().getStatut());
        assertFalse(result.route().isEmpty());
        assertFalse(result.feux().isEmpty());
        assertFalse(result.vehicules().isEmpty());
        assertEquals("INACTIVE", feu.scene(new TestingAuthenticationToken("other@example.test", null, "ROLE_CHAFFEUR")).statut());
    }

}
