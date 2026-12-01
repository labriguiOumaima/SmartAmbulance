package ma.pfa.ambulance.entity;

import java.time.Instant;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;

@Entity
@Table(name = "interventions")
public class InterventionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String statut;

    @Column(nullable = false)
    private boolean detourApplique;

    @Column(nullable = false)
    private double tempsSimulation;

    @Column(length = 150)
    private String destinationNom;

    @Column(length = 1000)
    private String description;

    private Double latitudeFinale;
    private Double longitudeFinale;

    @Column(nullable = false, updatable = false)
    private Instant dateCreation;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "utilisateur_id")
    private UtilisateurEntity utilisateur;

    protected InterventionEntity() {
    }

    public InterventionEntity(
            String statut,
            boolean detourApplique,
            double tempsSimulation,
            Double latitudeFinale,
            Double longitudeFinale
    ) {
        this.statut = statut;
        this.detourApplique = detourApplique;
        this.tempsSimulation = tempsSimulation;
        this.latitudeFinale = latitudeFinale;
        this.longitudeFinale = longitudeFinale;
    }

    @PrePersist
    private void initialiserDateCreation() {
        dateCreation = Instant.now();
    }

    public Long getId() { return id; }
    public String getStatut() { return statut; }
    public boolean isDetourApplique() { return detourApplique; }
    public double getTempsSimulation() { return tempsSimulation; }
    public String getDestinationNom() { return destinationNom; }
    public String getDescription() { return description; }
    public Double getLatitudeFinale() { return latitudeFinale; }
    public Double getLongitudeFinale() { return longitudeFinale; }
    public Instant getDateCreation() { return dateCreation; }

    @JsonIgnore
    public UtilisateurEntity getUtilisateur() {
        return utilisateur;
    }

    public void setUtilisateur(UtilisateurEntity utilisateur) {
        this.utilisateur = utilisateur;
    }

    public void setStatut(String statut) {
        this.statut = statut;
    }

    public void setDestinationNom(String destinationNom) {
        this.destinationNom = destinationNom.strip();
    }

    public void setDescription(String description) {
        this.description =
                description == null || description.isBlank()
                ? null
                : description.strip();
    }
}