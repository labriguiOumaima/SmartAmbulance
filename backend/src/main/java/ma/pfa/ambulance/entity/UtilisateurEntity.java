package ma.pfa.ambulance.entity;

import java.time.Instant;
import java.util.Locale;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;

@Entity
@Table(name = "utilisateurs")
public class UtilisateurEntity {

    public enum Role {
        CHAUFFEUR,
        ADMIN
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String nom;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @JsonIgnore
    @Column(nullable = false, length = 100)
    private String motDePasseHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(
            nullable = false,
            columnDefinition = "boolean default true"
    )
    private boolean actif = true;

    @Column(nullable = false, updatable = false)
    private Instant dateCreation;

    protected UtilisateurEntity() {
    }

    public UtilisateurEntity(
            String nom,
            String email,
            String motDePasseHash,
            Role role
    ) {
        setNom(nom);
        setEmail(email);
        this.motDePasseHash = motDePasseHash;
        this.role = role;
    }

    @PrePersist
    private void initialiserDate() {
        dateCreation = Instant.now();
    }

    public Long getId() { return id; }
    public String getNom() { return nom; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
    public boolean isActif() { return actif; }
    public Instant getDateCreation() { return dateCreation; }

    @JsonIgnore
    public String getMotDePasseHash() {
        return motDePasseHash;
    }

    public void setNom(String nom) {
        this.nom = nom.strip();
    }

    public void setEmail(String email) {
        this.email = email.strip().toLowerCase(Locale.ROOT);
    }

    public void setMotDePasseHash(String hash) {
        this.motDePasseHash = hash;
    }

    public void setActif(boolean actif) {
        this.actif = actif;
    }
}