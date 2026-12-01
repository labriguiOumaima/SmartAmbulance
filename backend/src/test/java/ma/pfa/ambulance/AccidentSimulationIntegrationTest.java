package ma.pfa.ambulance;

import java.util.Optional;

import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import ma.pfa.ambulance.service.ReseauSumoService;
import ma.pfa.ambulance.simulation.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.mockito.ArgumentCaptor;

import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(
        named = "SUMO_BINARY",
        matches = ".+"
)
class AccidentSimulationIntegrationTest {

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

        var interventions = mock(InterventionRepository.class);
        var utilisateurs = mock(UtilisateurRepository.class);

        when(utilisateurs.findByEmail(email))
                .thenReturn(Optional.of(utilisateur));

        when(interventions.save(any(InterventionEntity.class)))
                .thenAnswer(call -> call.getArgument(0));

        var config = new SumoConfiguration(
                System.getenv().getOrDefault("SUMO_DIRECTORY", ""),
                System.getenv("SUMO_BINARY")
        );

        var service = new AccidentSimulationService(
                config,
                new ReseauSumoService(),
                interventions,
                utilisateurs
        );

        var reference = service.run(false, false, 0);
        var controlled = service.run(true, false, 0);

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

        var captured = ArgumentCaptor.forClass(
                InterventionEntity.class
        );

        verify(interventions, times(2)).save(captured.capture());

        for (var intervention : captured.getAllValues()) {
            assertSame(
                    utilisateur,
                    intervention.getUtilisateur()
            );

            assertEquals(
                    "ARRIVEE",
                    intervention.getStatut()
            );
        }

        var savedControlled = captured.getAllValues().get(1);

        assertEquals(
                controlled.etat().tempsSimulation(),
                savedControlled.getTempsSimulation()
        );
    }
}